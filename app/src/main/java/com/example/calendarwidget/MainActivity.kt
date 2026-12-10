package com.example.calendarwidget

import android.Manifest
import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var grantButton: Button
    private lateinit var batteryButton: Button
    private lateinit var calendarScreen: CalendarScreen

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Simple programmatic UI so we don't need an extra layout file.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 96, 24, 48)
        }

        statusText = TextView(this).apply {
            textSize = 16f
        }

        grantButton = Button(this).apply {
            text = getString(R.string.grant_permission)
            setOnClickListener { requestCalendarPermission() }
        }

        batteryButton = Button(this).apply {
            setOnClickListener { requestIgnoreBatteryOptimizations() }
        }

        calendarScreen = CalendarScreen(this)

        root.addView(statusText)
        root.addView(grantButton)
        root.addView(batteryButton)
        root.addView(calendarScreen)
        setContentView(ScrollView(this).apply { addView(root) })

        WidgetUpdateWorker.enqueuePeriodic(this)
        updateStatusText()
    }

    override fun onResume() {
        super.onResume()
        updateStatusText()
    }

    private fun updateStatusText() {
        statusText.text = if (hasCalendarPermission()) {
            getString(R.string.permission_granted)
        } else {
            getString(R.string.permission_explainer)
        }
        if (hasCalendarPermission()) {
            TaskWidgetProvider.refreshAllWidgets(this)
        }
        // Once set up, get the setup messages out of the calendar's way.
        grantButton.visibility = if (hasCalendarPermission()) View.GONE else View.VISIBLE
        statusText.visibility =
            if (hasCalendarPermission() && hasWidget()) View.GONE else View.VISIBLE
        updateBatteryButtonState()
        calendarScreen.reload()
    }

    private fun hasWidget(): Boolean {
        val component = ComponentName(this, TaskWidgetProvider::class.java)
        return AppWidgetManager.getInstance(this).getAppWidgetIds(component).isNotEmpty()
    }

    private fun updateBatteryButtonState() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        val ignoringOptimizations = powerManager.isIgnoringBatteryOptimizations(packageName)
        batteryButton.visibility = if (ignoringOptimizations) View.GONE else View.VISIBLE
        batteryButton.text = getString(R.string.request_battery_optimization)
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
        )
    }

    private fun hasCalendarPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestCalendarPermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.READ_CALENDAR),
            REQUEST_CODE_CALENDAR
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        updateStatusText()
    }

    companion object {
        private const val REQUEST_CODE_CALENDAR = 1001
    }
}
