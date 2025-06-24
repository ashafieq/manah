package com.ashafieq.ararchery

import android.Manifest
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.MPImageFactory
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.vision.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerOptions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    private lateinit var poseLandmarker: PoseLandmarker
    private lateinit var cameraExecutor: ExecutorService

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPermissions(arrayOf(Manifest.permission.CAMERA), 10)

        // Init executor & PoseLandmarker
        cameraExecutor = Executors.newSingleThreadExecutor()
        setupPoseLandmarker()

        setContent {
            CameraPreviewView(poseLandmarker, cameraExecutor)
        }
    }

    private fun setupPoseLandmarker() {
        val options = PoseLandmarkerOptions.builder()
            .setBaseOptions(
                BaseOptions.builder()
                    .setModelAssetPath("pose_landmarker_lite.task")
                    .build()
            )
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build()

        poseLandmarker = PoseLandmarker.createFromOptions(this, options)
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }
}
fun processImageProxy(poseLandmarker: PoseLandmarker, imageProxy: ImageProxy) {
    val mediaImage = imageProxy.image ?: run {
        imageProxy.close()
        return
    }

    val mpImage = MPImageFactory.create(mediaImage, imageProxy.imageInfo.rotationDegrees)

    poseLandmarker.detectAsync(mpImage, System.currentTimeMillis()) { result, _ ->
        result?.landmarks()?.firstOrNull()?.forEachIndexed { index, landmark: NormalizedLandmark ->
            Log.d("POSE", "Landmark[$index]: (${landmark.x()}, ${landmark.y()})")
        }
    }

    imageProxy.close()
}

@Composable
fun CameraPreviewView(poseLandmarker: PoseLandmarker, cameraExecutor: ExecutorService) {
    val context = LocalContext.current

    AndroidView(
        factory = {
            val previewView = PreviewView(it)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)

            cameraProviderFuture.addListener({
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                    processImageProxy(poseLandmarker, imageProxy)
                }

                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    context as ComponentActivity, cameraSelector, preview, imageAnalysis
                )
            }, ContextCompat.getMainExecutor(context))

            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}
