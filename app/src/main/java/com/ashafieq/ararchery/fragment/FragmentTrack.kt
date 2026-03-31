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
import com.ashafieq.ararchery.MainActivity
import com.ashafieq.ararchery.R
import com.ashafieq.ararchery.databinding.FragmentTrackBinding
import com.ashafieq.ararchery.SessionManager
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
import kotlin.math.abs

class FragmentTrack : Fragment() {

    private lateinit var b: FragmentTrackBinding
    private lateinit var cameraExecutor: ExecutorService
    private var poseLandmarker: PoseLandmarker? = null
    private var lensFacing = CameraSelector.LENS_FACING_FRONT

    private var currentState = "idle"
    private var shotCount = 0

    private var lastWarningTime = 0L
    private val warningCooldown = 2000L

    // === FPS ===
    private var lastFrameTime = 0L
    private var fps = 0

    // === Session Data ===
    private var currentShotHasWarning = false
    private var currentShotElbowAngle = 0.0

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
        
        setupButtons()

        return b.root
    }

    private fun setupButtons() {
        b.btnBackFromTrack.setOnClickListener {
            (activity as? MainActivity)?.showDashboard()
        }

        b.btnStartSession.setOnClickListener {
            SessionManager.startSession()
            shotCount = 0
            b.btnStartSession.visibility = View.GONE
            b.btnEndSession.visibility = View.VISIBLE
            Toast.makeText(requireContext(), "Session Started!", Toast.LENGTH_SHORT).show()
        }

        b.btnEndSession.setOnClickListener {
            SessionManager.endSession()
            b.btnStartSession.visibility = View.VISIBLE
            b.btnEndSession.visibility = View.GONE
            
            // Navigate to Score Fragment
            (requireActivity() as MainActivity).b.bottomNavigationView.selectedItemId = R.id.nav_score
        }

        b.btnSwitchCamera.setOnClickListener {
            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                CameraSelector.LENS_FACING_BACK
            } else {
                CameraSelector.LENS_FACING_FRONT
            }
            b.overlay.isFrontCamera = (lensFacing == CameraSelector.LENS_FACING_FRONT)
            startCamera()
        }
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

            val cameraSelector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()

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

                val newState = detectArcheryPhase(landmarks)
                val warning = detectPostureWarning(landmarks)

                val didRelease = (newState == "released" && currentState != "released")
                val didStartPull = (newState == "pulling" && currentState != "pulling")
                
                currentState = newState

                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    b.overlay.landmarks = landmarks
                    b.overlay.phaseText = currentState
                    
                    
                    if (didStartPull) {
                        currentShotHasWarning = false
                        currentShotElbowAngle = 0.0
                    }

                    if (currentState == "pulling") {
                        val isFront = lensFacing == CameraSelector.LENS_FACING_FRONT
                        val shoulder = landmarks.getOrNull(if (isFront) 11 else 12)
                        val elbow = landmarks.getOrNull(if (isFront) 13 else 14)
                        val wrist = landmarks.getOrNull(if (isFront) 15 else 16)
                        if (shoulder != null && elbow != null && wrist != null) {
                            val angle = calculateElbowAngle(shoulder, elbow, wrist, b.overlay.width, b.overlay.height)
                            b.overlay.elbowAngle = "%.0f°".format(angle)
                            
                            // Update session temporary data
                            currentShotElbowAngle = angle
                            if (warning != null) currentShotHasWarning = true
                        }
                    } else {
                        b.overlay.elbowAngle = ""
                    }
                    
                    if (didRelease) {
                         shotCount++
                         b.overlay.shotCount = shotCount

                         if (SessionManager.isSessionActive) {
                             val diff = abs(180 - currentShotElbowAngle).toFloat()
                             var accScore = 100f - diff
                             if (accScore < 0) accScore = 0f
                             SessionManager.addShot(currentShotHasWarning, accScore)
                         }
                    }

                    // Cek jarak: Kurang Mundur
                    val distWarning = detectDistanceWarning(landmarks)
                    b.overlay.warningText = distWarning ?: ""

                    val now = System.currentTimeMillis()
                    if (warning != null && now - lastWarningTime > warningCooldown) {
                        lastWarningTime = now
                        Toast.makeText(requireContext(), warning, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .build()
 
        poseLandmarker = PoseLandmarker.createFromOptions(requireContext(), options)
    }

    private fun detectDistanceWarning(landmarks: List<NormalizedLandmark>): String? {
        val leftShoulder = landmarks.getOrNull(11) ?: return null
        val rightShoulder = landmarks.getOrNull(12) ?: return null
        val leftHip = landmarks.getOrNull(23) ?: return null
        val rightHip = landmarks.getOrNull(24) ?: return null
        val leftAnkle = landmarks.getOrNull(27) ?: return null
        val rightAnkle = landmarks.getOrNull(28) ?: return null

        // Cek lebar bahu relatif terhadap frame
        val shoulderWidth = abs(rightShoulder.x() - leftShoulder.x())
        
        // Landmark krusial yang harus terlihat sepenuhnya
        // Jika koordinat sangat dekat dengan tepi (0.0 atau 1.0), berarti terlalu dekat
        val threshold = 0.02
        val isTooClose = shoulderWidth > 0.45 || 
                         leftShoulder.y() < threshold || rightShoulder.y() < threshold ||
                         leftHip.y() > (1.0 - threshold) || rightHip.y() > (1.0 - threshold) ||
                         leftAnkle.y() > (1.0 - threshold) || rightAnkle.y() > (1.0 - threshold)

        return if (isTooClose) "KURANG MUNDUR" else null
    }

    inner class PoseAnalyzer : ImageAnalysis.Analyzer {
        @androidx.camera.core.ExperimentalGetImage
        override fun analyze(imageProxy: ImageProxy) {
            val mediaImage = imageProxy.image ?: return imageProxy.close()

            // Convert image → bitmap → MPImage
            val bitmap = toBitmap(mediaImage)
            val mpImage = BitmapImageBuilder(bitmap).build()

            poseLandmarker?.detectAsync(mpImage, System.currentTimeMillis())



            imageProxy.close()
        }
    }

    // ====================
    // LOGIKA FASE PANAHAN
    // ====================
    private fun detectArcheryPhase(landmarks: List<NormalizedLandmark>): String {
        val nose = landmarks.getOrNull(0) ?: return "idle"
        
        // Pilih index tangan berdasarkan camera (Front=Mirrored, Back=Normal)
        // Jika Front: Physical Right Hand dideteksi sebagai Left Index (19)
        // Jika Back: Physical Right Hand dideteksi sebagai Right Index (20)
        val activeHandIndex = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
            landmarks.getOrNull(19) 
        } else {
            landmarks.getOrNull(20)
        } ?: return "idle"

        val distX = abs(activeHandIndex.x() - nose.x())

        return when {
            distX < 0.05 && currentState == "idle" -> "pulling"
            distX > 0.10 && currentState == "pulling" -> "released"
            distX > 0.20 -> "idle"
            else -> currentState
        }
    }

    // ====================
    // DETEKSI POSTUR
    // ====================
    // ====================
    // DETEKSI POSTUR (MIRROR FIX)
    // ====================
    private fun detectPostureWarning(landmarks: List<NormalizedLandmark>): String? {
        // Mapping landmark berdasarkan camera
        val isFront = lensFacing == CameraSelector.LENS_FACING_FRONT
        
        val realLeftShoulder = landmarks.getOrNull(if (isFront) 12 else 11) ?: return null
        val realRightShoulder = landmarks.getOrNull(if (isFront) 11 else 12) ?: return null
        val realLeftElbow = landmarks.getOrNull(if (isFront) 14 else 13) ?: return null
        val realLeftHip = landmarks.getOrNull(if (isFront) 24 else 23) ?: return null
        val realRightHip = landmarks.getOrNull(if (isFront) 23 else 24) ?: return null

        // 1. Lengan Kiri (Bow Arm) Terlalu Turun
        val armDy = realLeftElbow.y() - realLeftShoulder.y() 
        val armDx = realLeftElbow.x() - realLeftShoulder.x()
        
        val armAngle = Math.toDegrees(Math.atan2(armDy.toDouble(), armDx.toDouble()))
        
        // Cek apakah lengan kiri turun > 20 derajat
        val isArmTooLow = if (armDx > 0) {
            armAngle > 20 
        } else {
            abs(armAngle) < 160 && armAngle > 0
        }

        if (isArmTooLow) return "⚠️ Lengan kiri terlalu turun"

        // 2. Badan Terlalu Miring
        val midShoulderX = (realLeftShoulder.x() + realRightShoulder.x()) / 2
        val midHipX = (realLeftHip.x() + realRightHip.x()) / 2
        
        val midShoulderY = (realLeftShoulder.y() + realRightShoulder.y()) / 2
        val midHipY = (realLeftHip.y() + realRightHip.y()) / 2
        val torsoHeight = abs(midHipY - midShoulderY)

        val leanOffsetX = abs(midShoulderX - midHipX)
        
        if (torsoHeight > 0 && (leanOffsetX / torsoHeight) > 0.15) {
            return "⚠️ Tubuh terlalu miring"
        }

        // 3. Bahu Kiri Terlalu Naik
        val shoulderDiff = realRightShoulder.y() - realLeftShoulder.y() 
        val shoulderWidth = abs(realRightShoulder.x() - realLeftShoulder.x())

        if (shoulderWidth > 0 && shoulderDiff > (0.15 * shoulderWidth)) {
            return "⚠️ Bahu kiri terlalu naik"
        }

        return null
    }

    // ====================
    // Fungsi Convert Image
    // ====================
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
            if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                postRotate(270f)
                postScale(-1f, 1f) // mirror kamera depan
            } else {
                postRotate(90f)
            }
        }

        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun calculateElbowAngle(
        a: NormalizedLandmark,
        b: NormalizedLandmark,
        c: NormalizedLandmark,
        w: Int,
        h: Int
    ): Double {
        val ax = a.x() * w
        val ay = a.y() * h
        val bx = b.x() * w
        val by = b.y() * h
        val cx = c.x() * w
        val cy = c.y() * h

        val angle1 = Math.atan2((cy - by).toDouble(), (cx - bx).toDouble())
        val angle2 = Math.atan2((ay - by).toDouble(), (ax - bx).toDouble())
        var deg = Math.toDegrees(angle1 - angle2)
        deg = Math.abs(deg)
        if (deg > 180) deg = 360 - deg
        return deg
    }

    override fun onDestroyView() {
        super.onDestroyView()
        cameraExecutor.shutdown()
        poseLandmarker?.close()
    }
}
