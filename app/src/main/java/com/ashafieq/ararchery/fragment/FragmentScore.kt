package com.ashafieq.ararchery.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.ashafieq.ararchery.MainActivity
import com.ashafieq.ararchery.databinding.FragmentScoreBinding
import com.ashafieq.ararchery.R

class FragmentScore : Fragment(){
    lateinit var b: FragmentScoreBinding
    private lateinit var thisParent: MainActivity
    private lateinit var v: View

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        b = FragmentScoreBinding.inflate(inflater, container, false)
        
        b.btnBack.setOnClickListener {
            (activity as? MainActivity)?.showDashboard()
        }
        
        b.btnEndSession.setOnClickListener {
            com.ashafieq.ararchery.SessionManager.endSession()
            (activity as? MainActivity)?.showDashboard()
        }

        return b.root
    }

    override fun onResume() {
        super.onResume()
        updateScore()
    }

    private fun updateScore() {
        val totalShot = com.ashafieq.ararchery.SessionManager.totalShots
        val formScore = com.ashafieq.ararchery.SessionManager.getFormScore()
        val accuracyScore = com.ashafieq.ararchery.SessionManager.getAccuracyScore()
        val averageScore = com.ashafieq.ararchery.SessionManager.getAverageScore()

        b.tvTotalShot.text = "$totalShot"
        b.tvFormScore.text = "%.0f%%".format(formScore)
        b.tvAccuracyScore.text = "%.0f%%".format(accuracyScore)
        b.tvAverageScore.text = "%.0f%%".format(averageScore)
    }
}