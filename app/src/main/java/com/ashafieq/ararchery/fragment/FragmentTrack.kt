package com.ashafieq.ararchery.fragment

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.*
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.ashafieq.ararchery.MainActivity
import com.ashafieq.ararchery.databinding.FragmentTrackBinding
import com.google.mediapipe.framework.AndroidPacketCreator
import com.google.mediapipe.framework.PacketGetter
import com.google.mediapipe.framework.TextureFrame
import com.google.mediapipe.formats.proto.LandmarkProto
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class FragmentTrack : Fragment() {

    lateinit var b: FragmentTrackBinding
    private lateinit var thisParent: MainActivity
    private lateinit var v: View
    private lateinit var cameraExecutor: ExecutorService
    private var pose: Pose? = null
    private var currentPhase: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        // Inisialisasi parent activity dan view binding
        thisParent = activity as MainActivity
        b = FragmentTrackBinding.inflate(inflater, container, false)
        v = b.root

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
        setupMediaPipePose()
        return v
    }

    private fun allPermissionsGranted() =
        ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())
        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(b.previewView.surfaceProvider)
            }
            val imageAnalyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor, PoseAnalyzer())
                }
            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    viewLifecycleOwner, cameraSelector, preview, imageAnalyzer
                )
            } catch (exc: Exception) {
                Log.e("CameraX", "Use case binding failed", exc)
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private fun setupMediaPipePose() {
        pose = Pose(
            requireContext(),
            PoseOptions.builder()
                .setStaticImageMode(false)
                .setModelComplexity(1)
                .setEnableSegmentation(false)
                .setSmoothLandmarks(true)
                .build()
        )
        pose?.setResultListener { result: PoseResult ->
            processPoseResult(result)
        }
    }

    inner class PoseAnalyzer : ImageAnalysis.Analyzer {
        override fun analyze(imageProxy: ImageProxy) {
            val mediaImage = imageProxy.image ?: run {
                imageProxy.close()
                return
            }
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            pose?.send(mediaImage, rotationDegrees)
            imageProxy.close()
        }
    }

    private fun processPoseResult(result: PoseResult) {
        val landmarks = result.poseLandmarks() ?: return
        // Analisis fase gerakan dan koreksi teknik
        val phase = detectArcheryPhase(landmarks)
        val correction = getTechniqueCorrection(landmarks, phase)
        if (phase != currentPhase) {
            currentPhase = phase
            requireActivity().runOnUiThread {
                Toast.makeText(requireContext(), "Fase: $phase", Toast.LENGTH_SHORT).show()
            }
        }
        // Tampilkan koreksi di overlay (bisa diganti dengan update UI lain)
        requireActivity().runOnUiThread {
            b.overlay.contentDescription = correction
        }
    }

    private fun detectArcheryPhase(landmarks: List<LandmarkProto.NormalizedLandmark>): String {
        // Contoh sederhana: gunakan posisi tangan kanan dan bahu
        val rightWrist = landmarks.getOrNull(16)
        val rightShoulder = landmarks.getOrNull(12)
        val leftShoulder = landmarks.getOrNull(11)
        if (rightWrist != null && rightShoulder != null && leftShoulder != null) {
            val dx = rightWrist.x - rightShoulder.x
            return when {
                dx < 0.1 -> "Drawing"
                dx in 0.1..0.25 -> "Holding"
                dx > 0.25 -> "Release"
                else -> "Unknown"
            }
        }
        return "Unknown"
    }

    private fun getTechniqueCorrection(landmarks: List<LandmarkProto.NormalizedLandmark>, phase: String): String {
        // Contoh koreksi sederhana
        val rightElbow = landmarks.getOrNull(14)
        val rightShoulder = landmarks.getOrNull(12)
        val rightWrist = landmarks.getOrNull(16)
        if (rightElbow != null && rightShoulder != null && rightWrist != null) {
            val elbowAngle = calculateAngle(rightShoulder, rightElbow, rightWrist)
            return when (phase) {
                "Drawing" -> if (elbowAngle < 150) "Luruskan siku kanan" else "Teknik benar"
                "Holding" -> if (elbowAngle < 160) "Siku kurang lurus saat holding" else "Teknik benar"
                "Release" -> "Lepaskan string dengan lembut"
                else -> ""
            }
        }
        return ""
    }

    private fun calculateAngle(a: LandmarkProto.NormalizedLandmark, b: LandmarkProto.NormalizedLandmark, c: LandmarkProto.NormalizedLandmark): Double {
        val ab = Pair(a.x - b.x, a.y - b.y)
        val cb = Pair(c.x - b.x, c.y - b.y)
        val dot = ab.first * cb.first + ab.second * cb.second
        val abLen = Math.sqrt(ab.first * ab.first + ab.second * ab.second)
        val cbLen = Math.sqrt(cb.first * cb.first + cb.second * cb.second)
        val cosAngle = dot / (abLen * cbLen + 1e-6)
        return Math.toDegrees(Math.acos(cosAngle.coerceIn(-1.0, 1.0)))
    }

    override fun onDestroyView() {
        super.onDestroyView()
        cameraExecutor.shutdown()
        pose?.close()
    }
}