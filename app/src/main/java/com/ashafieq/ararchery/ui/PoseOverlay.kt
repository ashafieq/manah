package com.ashafieq.ararchery.ui

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark

class PoseOverlay(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    var landmarks: List<NormalizedLandmark> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    var isFrontCamera: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var shotCount: Int = 0
    var phaseText: String = ""
    var elbowAngle: String = ""
    var warningText: String = ""

    private val circlePaintLeft = Paint().apply {
        color = Color.BLUE
        strokeWidth = 6f
        style = Paint.Style.FILL
    }
    private val circlePaintRight = Paint().apply {
        color = Color.RED
        strokeWidth = 6f
        style = Paint.Style.FILL
    }
    private val linePaint = Paint().apply {
        color = Color.YELLOW
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }
    private val textPaint = Paint().apply {
        color = Color.GREEN
        textSize = 80f
        typeface = Typeface.DEFAULT_BOLD
    }
    private val warningPaint = Paint().apply {
        color = Color.RED
        textSize = 90f
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val arcPaint = Paint().apply {
        color = Color.parseColor("#80FFD700") // Semi-transparent yellow
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (landmarks.isEmpty()) return

        // Landmark kiri dan kanan dibedakan warnanya
        val leftIndices = setOf(11, 13, 15, 23, 25, 27, 29, 31)
        val rightIndices = setOf(12, 14, 16, 24, 26, 28, 30, 32)

        for ((i, landmark) in landmarks.withIndex()) {
            val x = landmark.x() * width
            val y = landmark.y() * height
            val paint = when (i) {
                in leftIndices -> circlePaintLeft
                in rightIndices -> circlePaintRight
                else -> circlePaintRight
            }
            canvas.drawCircle(x, y, 8f, paint)
        }

        fun drawLine(startIdx: Int, endIdx: Int) {
            if (startIdx >= landmarks.size || endIdx >= landmarks.size) return
            val start = landmarks[startIdx]
            val end = landmarks[endIdx]
            canvas.drawLine(
                start.x() * width, start.y() * height,
                end.x() * width, end.y() * height,
                linePaint
            )
        }

        val connections = listOf(
            0 to 1, 1 to 2, 2 to 3, 3 to 7,
            0 to 4, 4 to 5, 5 to 6, 6 to 8,
            9 to 10,
            11 to 12, 11 to 13, 13 to 15,
            12 to 14, 14 to 16,
            11 to 23, 12 to 24,
            23 to 24,
            23 to 25, 25 to 27,
            24 to 26, 26 to 28,
            27 to 29, 29 to 31,
            28 to 30, 30 to 32
        )

        for ((start, end) in connections) drawLine(start, end)

        // Tambahkan teks status di layar (agak dibawah)
        if (phaseText.isNotEmpty()) {
            canvas.drawText("Fase: $phaseText", 30f, 600f, textPaint)
        }
        if (shotCount != -1) {
            canvas.drawText("Shot: $shotCount", 30f, 700f, textPaint)
        }

        // Draw Elbow Angle if available
        if (elbowAngle.isNotEmpty()) {
            val isFront = isFrontCamera
            val targetShoulder = landmarks.getOrNull(if (isFront) 11 else 12)
            val targetElbow = landmarks.getOrNull(if (isFront) 13 else 14)
            val targetWrist = landmarks.getOrNull(if (isFront) 15 else 16)

            if (targetShoulder != null && targetElbow != null && targetWrist != null) {
                val ex = targetElbow.x() * width
                val ey = targetElbow.y() * height
                val sx = targetShoulder.x() * width
                val sy = targetShoulder.y() * height
                val wx = targetWrist.x() * width
                val wy = targetWrist.y() * height

                // Draw Arc
                val radius = 80f
                val rect = RectF(ex - radius, ey - radius, ex + radius, ey + radius)
                
                // Calculate angles for vectors
                val angleShoulder = Math.toDegrees(Math.atan2((sy - ey).toDouble(), (sx - ex).toDouble()))
                val angleWrist = Math.toDegrees(Math.atan2((wy - ey).toDouble(), (wx - ex).toDouble()))
                
                // Normalize angles to 0-360
                val startAngle = angleWrist.toFloat()
                var sweepAngle = (angleShoulder - angleWrist).toFloat()
                
                // Adjust sweep to be the inner angle
                if (sweepAngle < -180) sweepAngle += 360
                if (sweepAngle > 180) sweepAngle -= 360

                canvas.drawArc(rect, startAngle, sweepAngle, true, arcPaint)

                // Draw Text near elbow
                canvas.drawText(elbowAngle, ex + 20f, ey - 20f, textPaint)
            }
        }

        // Draw Warning Text if any (Top Center)
        if (warningText.isNotEmpty()) {
            canvas.drawText(warningText, width / 2f, 150f, warningPaint)
        }
    }
}
