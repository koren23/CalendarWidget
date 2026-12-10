package com.example.calendarwidget

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.provider.CalendarContract
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class CalendarWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return CalendarRemoteViewsFactory(applicationContext)
    }
}

data class TaskItem(val title: String, val dateLabel: String, val beginMillis: Long)

class CalendarRemoteViewsFactory(private val context: Context) :
    RemoteViewsService.RemoteViewsFactory {

    private var items: MutableList<TaskItem> = mutableListOf()

    // How many days ahead to look. There's no cap on the number of events
    // shown any more -- the widget list is a native scrollable ListView, so
    // everything in this window is included and you scroll through it.
    private val daysAhead = 365

    // CalendarContract does not expose this constant on Instances.
    private val SYNC_ID_COLUMN = "_sync_id"

    override fun onCreate() {}

    override fun onDataSetChanged() {
        items = loadUpcomingEvents()
    }

    override fun onDestroy() {
        items.clear()
    }

    override fun getCount(): Int = items.size

    override fun getViewAt(position: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_item)
        val item = items[position]
        views.setTextViewText(R.id.item_task_name, item.title)
        views.setTextViewText(R.id.item_task_date, item.dateLabel)

        // Fill-in intent: combined with the PendingIntentTemplate set on the
        // ListView in TaskWidgetProvider, tapping this row opens the Calendar
        // app on this event's day.
        val fillInIntent = Intent().apply {
            data = CalendarContract.CONTENT_URI.buildUpon()
                .appendPath("time")
                .appendPath(item.beginMillis.toString())
                .build()
        }
        views.setOnClickFillInIntent(R.id.item_root, fillInIntent)

        return views
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = true

    private fun loadUpcomingEvents(): MutableList<TaskItem> {
        val result = mutableListOf<TaskItem>()

        // Requires READ_CALENDAR permission; if not granted, return an empty list
        // (the widget's empty view will explain what to do via the app).
        if (context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return result
        }

        val skipCalendarIds = findCalendarIdsToSkip()

        val now = Calendar.getInstance()
        val startMillis = now.timeInMillis
        val endCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, daysAhead) }
        val endMillis = endCal.timeInMillis

        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        android.content.ContentUris.appendId(uriBuilder, startMillis)
        android.content.ContentUris.appendId(uriBuilder, endMillis)
        val uri = uriBuilder.build()

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.ORIGINAL_ID,
            CalendarContract.Instances.ORIGINAL_SYNC_ID,
            SYNC_ID_COLUMN,
            CalendarContract.Instances.END
        )

        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )

            cursor?.let {
                val titleIdx = it.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIdx = it.getColumnIndex(CalendarContract.Instances.BEGIN)
                val allDayIdx = it.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val calendarIdIdx = it.getColumnIndex(CalendarContract.Instances.CALENDAR_ID)
                val eventIdIdx = it.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val originalIdIdx = it.getColumnIndex(CalendarContract.Instances.ORIGINAL_ID)
                val originalSyncIdIdx =
                    it.getColumnIndex(CalendarContract.Instances.ORIGINAL_SYNC_ID)
                val syncIdIdx = it.getColumnIndex(SYNC_ID_COLUMN)
                val endIdx = it.getColumnIndex(CalendarContract.Instances.END)

                // Repeating events already listed. Rows come sorted by start
                // time, so the first one seen is the closest occurrence.
                val seenSeries = mutableSetOf<String>()

                val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
                val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
                // All-day events are stored as UTC midnights.
                val allDayFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }

                while (it.moveToNext()) {
                    val calendarId = if (calendarIdIdx >= 0) it.getLong(calendarIdIdx) else -1L

                    if (skipCalendarIds.contains(calendarId)) {
                        continue
                    }

                    // An occurrence that was edited on its own is stored as a
                    // separate event pointing back to its series, so prefer the
                    // "original" ids.
                    val series = it.getString(originalSyncIdIdx)
                        ?: it.getString(syncIdIdx)
                        ?: it.getString(originalIdIdx)
                        ?: it.getString(eventIdIdx)
                    if (!seenSeries.add("$calendarId/$series")) {
                        continue
                    }

                    val title = it.getString(titleIdx) ?: "(No title)"
                    val begin = it.getLong(beginIdx)
                    val isAllDay = it.getInt(allDayIdx) != 0

                    val end = it.getLong(endIdx)
                    val dateLabel = if (isAllDay) {
                        // The stored end is the midnight after the last day.
                        val first = allDayFormat.format(Date(begin))
                        val last = allDayFormat.format(Date(end - 1))
                        if (first == last) first else "$first - $last"
                    } else {
                        val startDay = dateFormat.format(Date(begin))
                        val endDay = dateFormat.format(Date(end))
                        val startTime = timeFormat.format(Date(begin))
                        val endTime = timeFormat.format(Date(end))
                        when {
                            begin == end -> "$startDay, $startTime"
                            startDay == endDay -> "$startDay, $startTime - $endTime"
                            else -> "$startDay, $startTime - $endDay, $endTime"
                        }
                    }

                    result.add(TaskItem(title, dateLabel, begin))
                }
            }
        } finally {
            cursor?.close()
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
     * - Any calendar belonging to an account unchecked in the app.
     * - As a fallback, any calendar whose display name contains the word
     *   "holiday" (covers English-labeled holiday calendars from other
     *   providers).
     *
     * We query CalendarContract.Calendars directly (rather than trusting
     * columns tacked onto the Instances view) because that's the table
     * that reliably exposes VISIBLE and ACCOUNT_NAME.
     */
    private fun findCalendarIdsToSkip(): Set<Long> {
        val skipIds = mutableSetOf<Long>()
        val hiddenAccounts = AccountPrefs.hidden(context)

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

                    if (!isVisible || isHoliday || accountName in hiddenAccounts) {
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
