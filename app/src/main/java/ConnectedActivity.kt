package com.example.crestsosapp

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import android.view.ViewGroup
import android.widget.LinearLayout
import android.graphics.Typeface
import android.view.Gravity
import android.widget.ScrollView
import android.widget.Toast
import android.view.View
import android.content.Intent
import android.widget.Button

class ConnectedActivity : AppCompatActivity() {

    private lateinit var deviceName: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        deviceName = intent.getStringExtra("device_name") ?: "Smartwatch"

        // Create a vertical ScrollView to host the content
        val scrollView = ScrollView(this)
        val scrollParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        scrollView.layoutParams = scrollParams

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Add a top header TextView for device name
        val header = TextView(this).apply {
            text = "Connected to $deviceName"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 40)
        }
        rootLayout.addView(header)

        // Add simple cards for fitness and device info (placeholders)
        rootLayout.addView(createInfoCard("Steps", "5,432"))
        rootLayout.addView(createInfoCard("Heart Rate", "78 bpm"))
        rootLayout.addView(createInfoCard("Calories Burned", "235 kcal"))
        rootLayout.addView(createInfoCard("Sleep", "7h 45m"))

        // Example button to simulate an SOS alert or other feature
        val sosButton = Button(this).apply {
            text = "Send SOS Alert"
            setOnClickListener {
                Toast.makeText(this@ConnectedActivity, "SOS Alert Triggered!", Toast.LENGTH_SHORT).show()
                // You can add actual BLE write or SMS triggering logic here
            }
            setPadding(0, 20, 0, 0)
        }
        rootLayout.addView(sosButton)

        scrollView.addView(rootLayout)
        setContentView(scrollView)
    }

    // Helper function to create a simple info card UI
    private fun createInfoCard(title: String, value: String): CardView {
        val cardView = CardView(this).apply {
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 0, 0, 24)
            layoutParams = params
            radius = 20f
            cardElevation = 8f
            setContentPadding(32, 32, 32, 32)
        }

        val linearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val titleView = TextView(this).apply {
            text = title
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }

        val valueView = TextView(this).apply {
            text = value
            textSize = 28f
            setPadding(0, 12, 0, 0)
        }

        linearLayout.addView(titleView)
        linearLayout.addView(valueView)
        cardView.addView(linearLayout)

        return cardView
    }
}
