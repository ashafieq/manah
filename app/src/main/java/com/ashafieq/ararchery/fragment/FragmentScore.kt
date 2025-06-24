package com.ashafieq.ararchery.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.ashafieq.ararchery.MainActivity
import com.ashafieq.ararchery.databinding.FragmentScoreBinding

class FragmentScore : Fragment(){
    lateinit var b: FragmentScoreBinding
    private lateinit var thisParent: MainActivity
    private lateinit var v: View

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        // Inisialisasi parent activity dan view binding
        thisParent = activity as MainActivity
        b = FragmentScoreBinding.inflate(inflater, container, false)
        v = b.root

        return v
    }
}