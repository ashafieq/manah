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
import kotlin.math.abs

class FragmentTrack : Fragment() {

    private lateinit var b: FragmentTrackBinding
    private lateinit var cameraExecutor: ExecutorService
    private var poseLandmarker: PoseLandmarker? = null

    private var currentState = "idle"
    private var shotCount = 0

    private var lastWarningTime = 0L
    private val warningCooldown = 2000L

    // === FPS ===
    private var lastFrameTime = 0L
    private var fps = 0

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

                val newState = detectArcheryPhase(landmarks)
                val warning = detectPostureWarning(landmarks)

                // Hitung tembakan
                if (newState == "released" && currentState != "released") {
                    shotCount++
                }
                currentState = newState

                requireActivity().runOnUiThread {
                    b.overlay.landmarks = landmarks
                    b.overlay.phaseText = currentState
                    b.overlay.shotCount = shotCount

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
        // PERBAIKAN: Gunakan Index 19 (Left Index) untuk mendeteksi Tangan Kanan user (karena efek Mirror Kamera Depan)
        val nose = landmarks.getOrNull(0) ?: return "idle"
        val activeHandIndex = landmarks.getOrNull(19) ?: return "idle" // Index 19 = Left Index (Mapping ke Tangan Kanan real)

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
            postRotate(270f)
            postScale(-1f, 1f) // mirror kamera depan
        }

        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        cameraExecutor.shutdown()
        poseLandmarker?.close()
    }
}
