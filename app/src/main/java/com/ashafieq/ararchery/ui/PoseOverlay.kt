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

    var shotCount: Int = 0
    var phaseText: String = ""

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
        textSize = 48f
        typeface = Typeface.DEFAULT_BOLD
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

        // Tambahkan teks status di layar
        canvas.drawText("Fase: $phaseText", 30f, 60f, textPaint)
        canvas.drawText("Tembakan: $shotCount", 30f, 120f, textPaint)
    }
}
