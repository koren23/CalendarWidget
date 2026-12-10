package com.example.calendarwidget

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract

/** One occurrence of a calendar event. startDay and endDay are Julian days, both inclusive. */
data class Event(
    val title: String,
    val beginMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean,
    val startDay: Int,
    val endDay: Int
)

/** Calendar queries shared by the widget and the in-app calendar. */
object EventRepository {

    /**
     * Events overlapping the given range, ordered by start time. Empty if
     * READ_CALENDAR hasn't been granted.
     */
    fun load(context: Context, startMillis: Long, endMillis: Long): List<Event> {
        val result = mutableListOf<Event>()

        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return result
        }

        val skipCalendarIds = findCalendarIdsToSkip(context)

        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, startMillis)
        ContentUris.appendId(uriBuilder, endMillis)

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.START_DAY,
            CalendarContract.Instances.END_DAY,
            CalendarContract.Instances.CALENDAR_ID
        )

        context.contentResolver.query(
            uriBuilder.build(),
            projection,
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC"
        )?.use {
            while (it.moveToNext()) {
                if (skipCalendarIds.contains(it.getLong(6))) continue

                result.add(
                    Event(
                        title = it.getString(0) ?: "(No title)",
                        beginMillis = it.getLong(1),
                        endMillis = it.getLong(2),
                        isAllDay = it.getInt(3) != 0,
                        startDay = it.getInt(4),
                        endDay = it.getInt(5)
                    )
                )
            }
        }

        return result
    }

    /**
     * Returns the set of calendar IDs whose events should never be shown:
     * - Any calendar that's turned OFF (unchecked) in the Calendar app. This
     *   is read straight from the CalendarContract.Calendars.VISIBLE column,
     *   so it respects whatever you've toggled there -- e.g. disabling
     *   "חגי ישראל" (Israel holidays) -- regardless of its display language.
     * - Any Google-synced holiday calendar, detected via its account name
     *   pattern ("<lang>.<region>#holiday@group.v.calendar.google.com"),
     *   which Google uses for every holiday calendar in every locale. This
     *   catches holiday calendars even if you never explicitly hid them.
     * - As a fallback, any calendar whose display name contains the word
     *   "holiday" (covers English-labeled holiday calendars from other
     *   providers).
     *
     * We query CalendarContract.Calendars directly (rather than trusting
     * columns tacked onto the Instances view) because that's the table
     * that reliably exposes VISIBLE and ACCOUNT_NAME.
     */
    private fun findCalendarIdsToSkip(context: Context): Set<Long> {
        val skipIds = mutableSetOf<Long>()

        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME
        )

        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                null
            )

            cursor?.let {
                val idIdx = it.getColumnIndex(CalendarContract.Calendars._ID)
                val accountNameIdx = it.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
                val visibleIdx = it.getColumnIndex(CalendarContract.Calendars.VISIBLE)
                val nameIdx = it.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)

                while (it.moveToNext()) {
                    val id = it.getLong(idIdx)
                    val accountName = if (accountNameIdx >= 0) it.getString(accountNameIdx) else null
                    val isVisible = if (visibleIdx >= 0) it.getInt(visibleIdx) != 0 else true
                    val displayName = if (nameIdx >= 0) it.getString(nameIdx) else null

                    val isHoliday =
                        accountName?.contains("#holiday@group.v.calendar.google.com", ignoreCase = true) == true ||
                            displayName?.contains("holiday", ignoreCase = true) == true

                    if (!isVisible || isHoliday) {
                        skipIds.add(id)
                    }
                }
            }
        } finally {
            cursor?.close()
        }

        return skipIds
    }
}
