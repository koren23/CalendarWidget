package com.example.calendarwidget

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.CalendarContract
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var batteryButton: Button
    private lateinit var accountList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Simple programmatic UI so we don't need an extra layout file.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }

        statusText = TextView(this).apply {
            textSize = 16f
        }

        val grantButton = Button(this).apply {
            text = getString(R.string.grant_permission)
            setOnClickListener { requestCalendarPermission() }
        }

        batteryButton = Button(this).apply {
            setOnClickListener { requestIgnoreBatteryOptimizations() }
        }

        accountList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 48, 0, 0)
        }

        root.addView(statusText)
        root.addView(grantButton)
        root.addView(batteryButton)
        root.addView(accountList)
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
        updateBatteryButtonState()
        updateAccountList()
    }

    /** A checkbox per Google account, controlling what the widget lists. */
    private fun updateAccountList() {
        accountList.removeAllViews()
        if (!hasCalendarPermission()) return

        accountList.addView(TextView(this).apply {
            text = getString(R.string.accounts_title)
            textSize = 18f
        })

        val accounts = loadGoogleAccounts()
        if (accounts.isEmpty()) {
            accountList.addView(TextView(this).apply { text = getString(R.string.no_accounts) })
            return
        }

        val hidden = AccountPrefs.hidden(this)
        accounts.forEach { account ->
            accountList.addView(CheckBox(this).apply {
                text = account
                isChecked = account !in hidden
                setOnCheckedChangeListener { _, checked ->
                    AccountPrefs.setShown(context, account, checked)
                    TaskWidgetProvider.refreshAllWidgets(context)
                }
            })
        }
    }

    /** Google accounts that have at least one calendar on this device. */
    private fun loadGoogleAccounts(): List<String> {
        val accounts = sortedSetOf<String>()
        contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars.ACCOUNT_NAME),
            "${CalendarContract.Calendars.ACCOUNT_TYPE} = ?",
            arrayOf("com.google"),
            null
        )?.use {
            while (it.moveToNext()) {
                it.getString(0)?.let(accounts::add)
            }
        }
        return accounts.toList()
    }

    private fun updateBatteryButtonState() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        val ignoringOptimizations = powerManager.isIgnoringBatteryOptimizations(packageName)
        batteryButton.isEnabled = !ignoringOptimizations
        batteryButton.text = if (ignoringOptimizations) {
            getString(R.string.battery_optimization_granted)
        } else {
            getString(R.string.request_battery_optimization)
        }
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
