package com.ashafieq.ararchery.fragment

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.*
import android.media.Image
import android.os.Bundle
import android.util.Log
import android.view.*
import android.widget.Toast
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.ashafieq.ararchery.databinding.FragmentTrackBinding
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker.PoseLandmarkerOptions
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.*

class FragmentTrack : Fragment() {

    private lateinit var b: FragmentTrackBinding
    private lateinit var cameraExecutor: ExecutorService
    private var poseLandmarker: PoseLandmarker? = null

    private var currentState = "idle"
    private var shotCount = 0

    private var lastWarningTime = 0L
    private val warningCooldown = 2000L

    // === Enhanced State Tracking ===
    private var stateConfidence = 0f
    private val confidenceThreshold = 0.7f

    // Smoothing untuk mengurangi jitter
    private val historicalPositions = mutableListOf<ArcheryPoseData>()
    private val historySize = 5

    // Tracking waktu untuk velocity
    private var lastPoseTime = 0L
    private var lastWristPosition: Pair<Float, Float>? = null

    // Anchor detection
    private var anchorDetected = false
    private var anchorStartTime = 0L
    private val minAnchorTime = 300L // ms minimum di anchor

    // === Data Class untuk Pose ===
    data class ArcheryPoseData(
        val wristX: Float,
        val wristY: Float,
        val elbowAngle: Float,
        val shoulderDistance: Float,
        val handToFaceDistance: Float,
        val timestamp: Long
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        b = FragmentTrackBinding.inflate(inflater, container, false)
        cameraExecutor = Executors.newSingleThreadExecutor()

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(
                requireActivity(),
                arrayOf(Manifest.permission.CAMERA),
                10
            )
        }

        setupPoseLandmarker()
        return b.root
    }

    private fun allPermissionsGranted() =
        ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())

        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().apply {
                setSurfaceProvider(b.previewView.surfaceProvider)
            }

            val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analyzer.setAnalyzer(cameraExecutor, PoseAnalyzer())

            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    viewLifecycleOwner,
                    cameraSelector,
                    preview,
                    analyzer
                )
            } catch (e: Exception) {
                Log.e("CameraX", "Binding failed", e)
            }

        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private fun setupPoseLandmarker() {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("pose_landmarker_full.task")
            .build()

        val options = PoseLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setResultListener { result: PoseLandmarkerResult, _: MPImage ->
                val landmarks = result.landmarks().firstOrNull() ?: return@setResultListener

                // ✅ PANGGIL function simplified (BUKAN yang enhanced)
                val newState = detectArcheryPhaseSimplified(landmarks)
                val warning = detectPostureWarning(landmarks)

                // Hitung tembakan dengan validasi
                if (newState == "released" && currentState == "anchor") {
                    shotCount++
                    Log.d("ArcheryDetection", "🎯 Shot detected! Total: $shotCount")
                }

                currentState = newState

                requireActivity().runOnUiThread {
                    b.overlay.landmarks = landmarks
                    b.overlay.phaseText = "$currentState"
                    b.overlay.shotCount = shotCount

                    val now = System.currentTimeMillis()
                    if (warning != null && now - lastWarningTime > warningCooldown) {
                        lastWarningTime = now
                        Toast.makeText(requireContext(), warning, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setErrorListener { error ->
                Log.e("PoseLandmarker", "Error: ${error.message}")
            }
            .build()

        poseLandmarker = PoseLandmarker.createFromOptions(requireContext(), options)
    }

    inner class PoseAnalyzer : ImageAnalysis.Analyzer {
        @androidx.camera.core.ExperimentalGetImage
        override fun analyze(imageProxy: ImageProxy) {
            val mediaImage = imageProxy.image ?: return imageProxy.close()

            val bitmap = toBitmap(mediaImage)
            val mpImage = BitmapImageBuilder(bitmap).build()

            poseLandmarker?.detectAsync(mpImage, System.currentTimeMillis())

            imageProxy.close()
        }
    }

    // ====================
    // ENHANCED ARCHERY PHASE DETECTION
    // ====================

    private fun extractPoseData(landmarks: List<NormalizedLandmark>): ArcheryPoseData? {
        // Landmark indices (mirrored for front camera)
        val rightWrist = landmarks.getOrNull(16) ?: return null  // Drawing hand
        val rightElbow = landmarks.getOrNull(14) ?: return null
        val rightShoulder = landmarks.getOrNull(12) ?: return null
        val leftWrist = landmarks.getOrNull(15) ?: return null   // Bow hand
        val leftShoulder = landmarks.getOrNull(11) ?: return null
        val nose = landmarks.getOrNull(0) ?: return null

        // Calculate elbow angle (important for draw detection)
        val elbowAngle = calculateAngle(
            rightShoulder.x(), rightShoulder.y(),
            rightElbow.x(), rightElbow.y(),
            rightWrist.x(), rightWrist.y()
        )

        // Distance between shoulders (for normalization)
        val shoulderDistance = sqrt(
            (rightShoulder.x() - leftShoulder.x()).pow(2) +
                    (rightShoulder.y() - leftShoulder.y()).pow(2)
        )

        // Hand to face distance (anchor detection)
        val handToFaceDistance = sqrt(
            (rightWrist.x() - nose.x()).pow(2) +
                    (rightWrist.y() - nose.y()).pow(2)
        )

        return ArcheryPoseData(
            wristX = rightWrist.x(),
            wristY = rightWrist.y(),
            elbowAngle = elbowAngle,
            shoulderDistance = shoulderDistance,
            handToFaceDistance = handToFaceDistance,
            timestamp = System.currentTimeMillis()
        )
    }

    // ====================
    // SIMPLIFIED ARCHERY PHASE DETECTION
    // ====================

    private fun detectArcheryPhaseSimplified(landmarks: List<NormalizedLandmark>): String {
        // Key landmarks (remember: mirrored for front camera)
        val rightWrist = landmarks.getOrNull(16) ?: return currentState  // Drawing hand
        val rightElbow = landmarks.getOrNull(14) ?: return currentState
        val rightShoulder = landmarks.getOrNull(12) ?: return currentState
        val nose = landmarks.getOrNull(0) ?: return currentState

        // Calculate key metrics
        val handToFaceX = abs(rightWrist.x() - nose.x())
        val handToFaceY = abs(rightWrist.y() - nose.y())
        val handToFaceDistance = sqrt(handToFaceX.pow(2) + handToFaceY.pow(2))

        val elbowAngle = calculateAngle(
            rightShoulder.x(), rightShoulder.y(),
            rightElbow.x(), rightElbow.y(),
            rightWrist.x(), rightWrist.y()
        )

        // Hand height relative to shoulder
        val handAboveShoulder = rightWrist.y() < rightShoulder.y()

        // Calculate velocity
        val currentTime = System.currentTimeMillis()
        var velocity = 0f
        if (lastWristPosition != null && lastPoseTime > 0) {
            val timeDelta = (currentTime - lastPoseTime) / 1000f
            if (timeDelta > 0) {
                val distance = sqrt(
                    (rightWrist.x() - lastWristPosition!!.first).pow(2) +
                            (rightWrist.y() - lastWristPosition!!.second).pow(2)
                )
                velocity = distance / timeDelta
            }
        }
        lastWristPosition = Pair(rightWrist.x(), rightWrist.y())
        lastPoseTime = currentTime

        // Debug log
        Log.d("ArcheryPhase", """
        Current: $currentState
        handToFace: ${String.format("%.3f", handToFaceDistance)}
        elbowAngle: ${elbowAngle.toInt()}°
        velocity: ${String.format("%.3f", velocity)}
        handRaised: $handAboveShoulder
    """.trimIndent())

        // State machine with clear conditions
        return when (currentState) {
            "idle" -> {
                // Move to setup when hands are raised
                if (handAboveShoulder && elbowAngle > 100) {
                    Log.d("ArcheryPhase", "✅ idle → setup")
                    "setup"
                } else {
                    "idle"
                }
            }

            "setup" -> {
                // Move to pulling when hand starts moving toward face
                if (handToFaceDistance < 0.35f && elbowAngle < 150) {
                    Log.d("ArcheryPhase", "✅ setup → pulling")
                    "pulling"
                }
                // Back to idle if hands drop
                else if (!handAboveShoulder) {
                    Log.d("ArcheryPhase", "⬅️ setup → idle")
                    "idle"
                }
                else {
                    "setup"
                }
            }

            "pulling" -> {
                // Move to anchor when hand is very close to face
                if (handToFaceDistance < 0.18f && velocity < 0.03f) {
                    Log.d("ArcheryPhase", "✅ pulling → anchor")
                    anchorDetected = true
                    anchorStartTime = System.currentTimeMillis()
                    "anchor"
                }
                // Back to setup if hand moves away
                else if (handToFaceDistance > 0.30f) {
                    Log.d("ArcheryPhase", "⬅️ pulling → setup")
                    "setup"
                }
                else {
                    "pulling"
                }
            }

            "anchor" -> {
                // Check if held for minimum time
                val anchorDuration = System.currentTimeMillis() - anchorStartTime
                val anchorStable = anchorDuration > minAnchorTime

                // Move to released when hand moves away quickly
                if (handToFaceDistance > 0.18f && velocity > 0.03f && anchorStable) {
                    Log.d("ArcheryPhase", "✅ anchor → released 🎯")
                    "released"
                }
                // Back to pulling if lost anchor too early
                else if (handToFaceDistance > 0.20f && !anchorStable) {
                    Log.d("ArcheryPhase", "⬅️ anchor → pulling")
                    anchorDetected = false
                    "pulling"
                }
                else {
                    "anchor"
                }
            }

            "released" -> {
                // Return to idle after short delay
                if (handToFaceDistance > 0.30f || !handAboveShoulder) {
                    Log.d("ArcheryPhase", "✅ released → idle")
                    "idle"
                } else {
                    "released"
                }
            }

            else -> "idle"
        }
    }


    // ====================
    // HELPER FUNCTIONS
    // ====================

    private fun calculateAngle(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        x3: Float, y3: Float
    ): Float {
        val angle1 = atan2((y1 - y2).toDouble(), (x1 - x2).toDouble())
        val angle2 = atan2((y3 - y2).toDouble(), (x3 - x2).toDouble())
        var angle = Math.toDegrees(abs(angle1 - angle2))
        if (angle > 180) angle = 360 - angle
        return angle.toFloat()
    }

    private fun addToHistory(poseData: ArcheryPoseData) {
        historicalPositions.add(poseData)
        if (historicalPositions.size > historySize) {
            historicalPositions.removeAt(0)
        }
    }

    private fun getSmoothedPose(): ArcheryPoseData? {
        if (historicalPositions.isEmpty()) return null

        val avgWristX = historicalPositions.map { it.wristX }.average().toFloat()
        val avgWristY = historicalPositions.map { it.wristY }.average().toFloat()
        val avgElbowAngle = historicalPositions.map { it.elbowAngle }.average().toFloat()
        val avgShoulderDist = historicalPositions.map { it.shoulderDistance }.average().toFloat()
        val avgHandToFace = historicalPositions.map { it.handToFaceDistance }.average().toFloat()

        return ArcheryPoseData(
            wristX = avgWristX,
            wristY = avgWristY,
            elbowAngle = avgElbowAngle,
            shoulderDistance = avgShoulderDist,
            handToFaceDistance = avgHandToFace,
            timestamp = System.currentTimeMillis()
        )
    }

    private fun calculateWristVelocity(currentPose: ArcheryPoseData): Float {
        val lastPos = lastWristPosition
        val currentTime = System.currentTimeMillis()

        if (lastPos == null || lastPoseTime == 0L) {
            lastWristPosition = Pair(currentPose.wristX, currentPose.wristY)
            lastPoseTime = currentTime
            return 0f
        }

        val timeDelta = (currentTime - lastPoseTime) / 1000f // seconds
        if (timeDelta == 0f) return 0f

        val distance = sqrt(
            (currentPose.wristX - lastPos.first).pow(2) +
                    (currentPose.wristY - lastPos.second).pow(2)
        )

        val velocity = distance / timeDelta

        lastWristPosition = Pair(currentPose.wristX, currentPose.wristY)
        lastPoseTime = currentTime

        return velocity
    }

    // ====================
    // DETEKSI POSTUR (Existing code)
    // ====================
    private fun detectPostureWarning(landmarks: List<NormalizedLandmark>): String? {
        val leftShoulder = landmarks.getOrNull(11) ?: return null
        val rightShoulder = landmarks.getOrNull(12) ?: return null
        val leftElbow = landmarks.getOrNull(13) ?: return null
        val leftHip = landmarks.getOrNull(23) ?: return null
        val rightHip = landmarks.getOrNull(24) ?: return null

        val shoulderTilt = abs(leftShoulder.y() - rightShoulder.y())
        val hipTilt = abs(leftHip.y() - rightHip.y())
        val bodyTilt = abs(shoulderTilt - hipTilt)
        val elbowDiff = leftElbow.y() - leftShoulder.y()

        return when {
            bodyTilt > 0.08 -> "⚠️ Tubuh terlalu miring"
            elbowDiff > 0.18 -> "⚠️ Lengan kiri terlalu turun"
            else -> null
        }
    }

    private fun toBitmap(image: Image): Bitmap {
        val yBuffer = image.planes[0].buffer
        val uBuffer = image.planes[1].buffer
        val vBuffer = image.planes[2].buffer

        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()

        val nv21 = ByteArray(ySize + uSize + vSize)
        yBuffer.get(nv21, 0, ySize)
        vBuffer.get(nv21, ySize, vSize)
        uBuffer.get(nv21, ySize + vSize, uSize)

        val yuvImage = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
        val out = ByteArrayOutputStream()
        yuvImage.compressToJpeg(Rect(0, 0, image.width, image.height), 100, out)

        val bitmap = BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())

        val matrix = Matrix().apply {
            postRotate(270f)
            postScale(-1f, 1f)
        }

        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        cameraExecutor.shutdown()
        poseLandmarker?.close()
    }
}