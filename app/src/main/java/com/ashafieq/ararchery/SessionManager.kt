package com.ashafieq.ararchery

object SessionManager {
    var isSessionActive: Boolean = false
    var totalShots: Int = 0
    var goodFormShots: Int = 0
    var totalAccuracyScore: Float = 0f
    
    // Helper to store individual shot accuracy
    val shotAccuracyScores = mutableListOf<Float>()

    fun startSession() {
        isSessionActive = true
        totalShots = 0
        goodFormShots = 0
        totalAccuracyScore = 0f
        shotAccuracyScores.clear()
    }

    fun endSession() {
        isSessionActive = false
    }

    fun addShot(hasWarning: Boolean, accuracyScore: Float) {
        if (!isSessionActive) return
        
        totalShots++
        if (!hasWarning) {
            goodFormShots++
        }
        totalAccuracyScore += accuracyScore
        shotAccuracyScores.add(accuracyScore)
    }

    fun getFormScore(): Float {
        if (totalShots == 0) return 0f
        return (goodFormShots.toFloat() / totalShots.toFloat()) * 100f
    }

    fun getAccuracyScore(): Float {
        if (totalShots == 0) return 0f
        return totalAccuracyScore / totalShots
    }

    fun getAverageScore(): Float {
        if (totalShots == 0) return 0f
        return (getFormScore() + getAccuracyScore()) / 2f
    }
}
