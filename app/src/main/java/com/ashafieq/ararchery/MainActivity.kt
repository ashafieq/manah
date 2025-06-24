package com.ashafieq.ararchery

import android.graphics.Color
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.FragmentTransaction
import com.ashafieq.ararchery.databinding.ActivityMainBinding
import com.ashafieq.ararchery.fragment.FragmentScore
import com.ashafieq.ararchery.fragment.FragmentTrack
import com.google.android.material.navigation.NavigationBarView

class MainActivity : AppCompatActivity(), NavigationBarView.OnItemSelectedListener {

    lateinit var b: ActivityMainBinding

    lateinit var fTrack: FragmentTrack
    lateinit var fScore: FragmentScore
    lateinit var ft : FragmentTransaction

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)


        b.bottomNavigationView.setOnItemSelectedListener(this)

        fTrack = FragmentTrack()
        fScore = FragmentScore()

        b.bottomNavigationView.setSelectedItemId(R.id.nav_track)

        ft = supportFragmentManager.beginTransaction()


        // Tampilkan fragment
        supportFragmentManager.beginTransaction()
            .replace(R.id.frameLayout, fTrack)
            .commit()

        // Tampilkan background putih dan buat layout terlihat
        b.frameLayout.setBackgroundColor(Color.WHITE)
        b.frameLayout.visibility = View.VISIBLE

    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        when(item.itemId){
            R.id.nav_track -> {

                supportFragmentManager.beginTransaction()
                    .replace(R.id.frameLayout, fTrack)
                    .commit()

                b.frameLayout.setBackgroundColor(Color.WHITE)
                b.frameLayout.visibility = View.VISIBLE
            }
            R.id.nav_scor -> {

                supportFragmentManager.beginTransaction()
                    .replace(R.id.frameLayout, fScore)
                    .commit()

                b.frameLayout.setBackgroundColor(Color.WHITE)
                b.frameLayout.visibility = View.VISIBLE
            }

        }
        return true
    }

}
