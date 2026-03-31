package com.ashafieq.ararchery

import android.graphics.Color
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.FragmentTransaction
import com.ashafieq.ararchery.databinding.ActivityMainBinding
import com.ashafieq.ararchery.fragment.FragmentDashboard
import com.ashafieq.ararchery.fragment.FragmentExercise
import com.ashafieq.ararchery.fragment.FragmentQuickTips
import com.ashafieq.ararchery.fragment.FragmentScore
import com.ashafieq.ararchery.fragment.FragmentTrack
import com.google.android.material.navigation.NavigationBarView
import androidx.core.view.GravityCompat
import android.widget.Toast
import com.google.android.material.navigation.NavigationView

class MainActivity : AppCompatActivity(), NavigationBarView.OnItemSelectedListener, NavigationView.OnNavigationItemSelectedListener {

    lateinit var b: ActivityMainBinding

    lateinit var fHome: FragmentDashboard
    lateinit var fTrack: FragmentTrack
    lateinit var fScore: FragmentScore
    lateinit var fQuickTips: FragmentQuickTips
    lateinit var fExercise: FragmentExercise

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.bottomNavigationView.setOnItemSelectedListener(this)
        b.navView.setNavigationItemSelectedListener(this)

        fHome = FragmentDashboard()
        fTrack = FragmentTrack()
        fScore = FragmentScore()
        fQuickTips = FragmentQuickTips()
        fExercise = FragmentExercise()

        showDashboard()
    }

    fun showDashboard() {
        b.bottomNavigationView.visibility = View.GONE
        supportFragmentManager.beginTransaction()
            .replace(R.id.frameLayout, fHome)
            .commit()
    }

    fun showTracking() {
        b.bottomNavigationView.visibility = View.VISIBLE
        if (b.bottomNavigationView.selectedItemId != R.id.nav_track) {
            b.bottomNavigationView.selectedItemId = R.id.nav_track
        } else {
            supportFragmentManager.beginTransaction()
                .replace(R.id.frameLayout, fTrack)
                .commit()
        }
    }

    fun showExercise() {
        b.bottomNavigationView.visibility = View.GONE
        supportFragmentManager.beginTransaction()
            .replace(R.id.frameLayout, fExercise)
            .commit()
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        when(item.itemId) {
            R.id.nav_track -> {
                showTracking()
            }
            R.id.nav_score -> {
                supportFragmentManager.beginTransaction()
                    .replace(R.id.frameLayout, fScore)
                    .commit()
            }
            R.id.nav_quick_tips -> {
                supportFragmentManager.beginTransaction()
                    .replace(R.id.frameLayout, fQuickTips)
                    .addToBackStack(null)
                    .commit()
                b.drawerLayout.closeDrawer(GravityCompat.START)
            }
            R.id.nav_logout -> {
                Toast.makeText(this, "Logged Out", Toast.LENGTH_SHORT).show()
                b.drawerLayout.closeDrawer(GravityCompat.START)
            }
        }
        return true
    }

    fun openDrawer() {
        b.drawerLayout.openDrawer(GravityCompat.START)
    }

}
