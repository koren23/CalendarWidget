package com.example.calendarwidget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle

/** Invisible screen behind the widget header: reload the tasks, open Google Calendar. */
class OpenCalendarActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        TaskWidgetProvider.refreshAllWidgets(this)
        openCalendar()
        finish()
    }

    private fun openCalendar() {
        // Fall back to whatever calendar app there is if Google's is missing.
        val intent = packageManager.getLaunchIntentForPackage(GOOGLE_CALENDAR)
            ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            // No calendar app at all: the tap just reloads the tasks.
        }
    }

    companion object {
        private const val GOOGLE_CALENDAR = "com.google.android.calendar"
    }
}
