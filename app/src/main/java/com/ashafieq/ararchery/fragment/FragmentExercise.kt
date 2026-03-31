package com.ashafieq.ararchery.fragment

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.*
import android.media.Image
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.ashafieq.ararchery.MainActivity
import com.ashafieq.ararchery.databinding.FragmentExerciseBinding
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker.PoseLandmarkerOptions
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class FragmentExercise : Fragment() {

    private lateinit var b: FragmentExerciseBinding
    private lateinit var cameraExecutor: ExecutorService

    private var poseLandmarker: PoseLandmarker? = null
    private var lensFacing = CameraSelector.LENS_FACING_FRONT

    private val exercises = listOf(
        "Overhead Stretch" to "Stretch your arms above your head. Keep your back straight.",
        "Shoulder Stretch" to "Pull one arm across your chest. Hold for 10 seconds."
    )

    private var currentExerciseIndex = 0
    private var lastTimestamp = 0L

    // Countdown logic
    private var isCountingDown = false
    private var countdownValue = 8
    private var timerRunnable: Runnable? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        b = FragmentExerciseBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()

        setupButtons()
        updateExerciseUI()

        setupPoseLandmarker()

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 10)
        }
    }

    private fun setupButtons() {

        b.btnBackFromExercise.setOnClickListener {
            (activity as? MainActivity)?.showDashboard()
        }

        b.btnNextExercise.setOnClickListener {
            resetTimer()
            currentExerciseIndex =
                (currentExerciseIndex + 1) % exercises.size

            updateExerciseUI()
        }
    }

    private fun resetTimer() {
        handler.removeCallbacksAndMessages(null)
        isCountingDown = false
        countdownValue = 8
        b.tvTimer.visibility = View.GONE
    }

    private fun startCountdown() {
        if (isCountingDown) return
        isCountingDown = true
        b.tvTimer.visibility = View.VISIBLE
        b.tvTimer.text = countdownValue.toString()

        timerRunnable = object : Runnable {
            override fun run() {
                if (countdownValue > 1) {
                    countdownValue--
                    b.tvTimer.text = countdownValue.toString()
                    handler.postDelayed(this, 1000)
                } else {
                    b.tvTimer.text = "COMPLETE!"
                    b.tvTimer.setTextColor(Color.GREEN)
                    isCountingDown = false
                }
            }
        }
        handler.postDelayed(timerRunnable!!, 1000)
    }

    private fun updateExerciseUI() {

        val (name, desc) = exercises[currentExerciseIndex]

        b.tvExerciseName.text = name
        b.tvExerciseDesc.text = desc
        b.tvTimer.setTextColor(Color.WHITE)
        b.tvTimer.text = "8"
    }

    private fun allPermissionsGranted(): Boolean {

        return ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {

        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == 10 &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {

            startCamera()
        }
    }

    private fun startCamera() {

        val cameraProviderFuture =
            ProcessCameraProvider.getInstance(requireContext())

        cameraProviderFuture.addListener({

            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().apply {

                setSurfaceProvider(
                    b.previewView.surfaceProvider
                )
            }

            val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(
                    ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                )
                .build()

            analyzer.setAnalyzer(
                cameraExecutor,
                PoseAnalyzer()
            )

            val cameraSelector =
                CameraSelector.Builder()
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

                Log.e("Exercise", "Camera bind failed", e)
            }

        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private fun setupPoseLandmarker() {

        val baseOptions =
            BaseOptions.builder()
                .setModelAssetPath(
                    "pose_landmarker_full.task"
                )
                .build()

        val options =
            PoseLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setResultListener { result: PoseLandmarkerResult, _: MPImage ->

                    val landmarks =
                        result.landmarks().firstOrNull()
                            ?: return@setResultListener

                    activity?.runOnUiThread {

                        if (!isAdded) return@runOnUiThread

                        b.overlay.landmarks = landmarks
                        b.overlay.phaseText = ""
                        b.overlay.shotCount = -1

                        // Cek jarak: Kurang Mundur
                        val distWarning = detectDistanceWarning(landmarks)
                        b.overlay.warningText = distWarning ?: ""

                        checkPoseAndStartTimer(landmarks)
                    }
                }
                .build()

        try {

            poseLandmarker =
                PoseLandmarker.createFromOptions(
                    requireContext(),
                    options
                )

        } catch (e: Exception) {

            Log.e(
                "Exercise",
                "PoseLandmarker init failed",
                e
            )
        }
    }

    private fun detectDistanceWarning(landmarks: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>): String? {
        val leftShoulder = landmarks.getOrNull(11) ?: return null
        val rightShoulder = landmarks.getOrNull(12) ?: return null
        val leftHip = landmarks.getOrNull(23) ?: return null
        val rightHip = landmarks.getOrNull(24) ?: return null
        val leftAnkle = landmarks.getOrNull(27) ?: return null
        val rightAnkle = landmarks.getOrNull(28) ?: return null

        // Cek lebar bahu relatif terhadap frame
        val shoulderWidth = kotlin.math.abs(rightShoulder.x() - leftShoulder.x())
        
        // Landmark krusial yang harus terlihat sepenuhnya
        val threshold = 0.02
        val isTooClose = shoulderWidth > 0.45 || 
                         leftShoulder.y() < threshold || rightShoulder.y() < threshold ||
                         leftHip.y() > (1.0 - threshold) || rightHip.y() > (1.0 - threshold) ||
                         leftAnkle.y() > (1.0 - threshold) || rightAnkle.y() > (1.0 - threshold)

        return if (isTooClose) "KURANG MUNDUR" else null
    }

    private fun checkPoseAndStartTimer(landmarks: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>) {
        if (isCountingDown || b.tvTimer.text == "COMPLETE!") return

        val nose = landmarks.getOrNull(0) ?: return
        val lw = landmarks.getOrNull(15) ?: return
        val rw = landmarks.getOrNull(16) ?: return

        if (lw.y() < nose.y() && rw.y() < nose.y()) {
            activity?.runOnUiThread { startCountdown() }
        }
    }

    inner class PoseAnalyzer : ImageAnalysis.Analyzer {

        @androidx.camera.core.ExperimentalGetImage
        override fun analyze(imageProxy: ImageProxy) {

            try {

                val mediaImage =
                    imageProxy.image ?: return

                val bitmap =
                    toBitmap(mediaImage) ?: return

                val mpImage =
                    BitmapImageBuilder(bitmap).build()

                val timestamp =
                    System.currentTimeMillis()

                if (timestamp > lastTimestamp) {

                    poseLandmarker?.detectAsync(
                        mpImage,
                        timestamp
                    )

                    lastTimestamp = timestamp
                }

            } catch (e: Exception) {

                Log.e(
                    "Exercise",
                    "Analyzer error",
                    e
                )

            } finally {

                imageProxy.close()
            }
        }
    }

    private fun toBitmap(image: Image): Bitmap? {

        return try {

            val yBuffer = image.planes[0].buffer
            val uBuffer = image.planes[1].buffer
            val vBuffer = image.planes[2].buffer

            val ySize = yBuffer.remaining()
            val uSize = uBuffer.remaining()
            val vSize = vBuffer.remaining()

            val nv21 =
                ByteArray(ySize + uSize + vSize)

            yBuffer.get(nv21, 0, ySize)
            vBuffer.get(nv21, ySize, vSize)
            uBuffer.get(
                nv21,
                ySize + vSize,
                uSize
            )

            val yuvImage =
                YuvImage(
                    nv21,
                    ImageFormat.NV21,
                    image.width,
                    image.height,
                    null
                )

            val out =
                ByteArrayOutputStream()

            yuvImage.compressToJpeg(
                Rect(
                    0,
                    0,
                    image.width,
                    image.height
                ),
                90,
                out
            )

            val bitmap =
                BitmapFactory.decodeByteArray(
                    out.toByteArray(),
                    0,
                    out.size()
                )

            val matrix = Matrix()

            if (lensFacing ==
                CameraSelector.LENS_FACING_FRONT
            ) {

                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)

            } else {

                matrix.postRotate(90f)
            }

            Bitmap.createBitmap(
                bitmap,
                0,
                0,
                bitmap.width,
                bitmap.height,
                matrix,
                true
            )

        } catch (e: Exception) {

            Log.e(
                "Exercise",
                "Bitmap conversion failed",
                e
            )

            null
        }
    }

    override fun onDestroyView() {

        super.onDestroyView()
        handler.removeCallbacksAndMessages(null)

        cameraExecutor.shutdown()

        poseLandmarker?.close()
        poseLandmarker = null
    }
}