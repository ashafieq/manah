package com.ashafieq.ararchery.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.ashafieq.ararchery.MainActivity
import com.ashafieq.ararchery.R
import com.ashafieq.ararchery.databinding.FragmentDashboardBinding
import com.ashafieq.ararchery.SessionManager

class FragmentDashboard : Fragment() {

    private lateinit var b: FragmentDashboardBinding

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        b = FragmentDashboardBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        b.btnLiveTracking.setOnClickListener {
            (activity as? MainActivity)?.showTracking()
        }

        b.ivProfile.setOnClickListener {
            (activity as? MainActivity)?.openDrawer()
        }

        b.btnExercise.setOnClickListener {
            (activity as? MainActivity)?.showExercise()
        }

        updateStats()
    }

    override fun onResume() {
        super.onResume()
        updateStats()
    }

    private fun updateStats() {
        b.tvTotalShotToday.text = "${SessionManager.totalShots}"
        b.tvFormScore.text = "%.0f%%".format(SessionManager.getFormScore())
        b.tvAccuracyScore.text = "%.0f%%".format(SessionManager.getAccuracyScore())
        b.tvSessionCompleted.text = if (SessionManager.totalShots > 0 && !SessionManager.isSessionActive) "1" else "0"
    }
}
