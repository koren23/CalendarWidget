package com.example.calendarwidget

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.provider.CalendarContract
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class CalendarWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return CalendarRemoteViewsFactory(applicationContext)
    }
}

data class TaskItem(val title: String, val dateLabel: String, val beginMillis: Long)

sealed class WidgetRow {
    data class SectionHeader(val label: String) : WidgetRow()
    data class Task(val item: TaskItem) : WidgetRow()
}

private enum class Section(val label: String) {
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    THIS_WEEK("This Week"),
    NEXT_WEEK("Next Week"),
    THIS_MONTH("This Month"),
    NEXT_MONTH("Next Month"),
    SOON("Soon"),
    THIS_YEAR("This Year"),
    NEXT_YEAR("Next Year"),
    LATER("Later"),
    FAR_AWAY("Far Away"),
}

private data class SectionBoundaries(
    val todayEnd: Long,
    val tomorrowEnd: Long,
    val thisWeekEnd: Long,
    val nextWeekEnd: Long,
    val thisMonthEnd: Long,
    val nextMonthEnd: Long,
    val soonEnd: Long,
    val thisYearEnd: Long,
    val nextYearEnd: Long,
    val laterEnd: Long,
)

class CalendarRemoteViewsFactory(private val context: Context) :
    RemoteViewsService.RemoteViewsFactory {

    private var items: MutableList<WidgetRow> = mutableListOf()
    private var theme: WidgetTheme = WidgetTheme.DARK

    // How many days ahead to look. There's no cap on the number of events
    // shown any more -- the widget list is a native scrollable ListView, so
    // everything in this window is included and you scroll through it.
    // 5 years so the "Later" (up to 3 years) and "Far Away" (beyond that)
    // sections can actually have something to show.
    private val daysAhead = 365 * 5

    // CalendarContract does not expose this constant on Instances.
    private val SYNC_ID_COLUMN = "_sync_id"

    override fun onCreate() {}

    override fun onDataSetChanged() {
        theme = WidgetPrefs.getTheme(context)
        items = buildRows(loadUpcomingEvents())
    }

    override fun onDestroy() {
        items.clear()
    }

    override fun getCount(): Int = items.size

    override fun getViewAt(position: Int): RemoteViews {
        return when (val row = items[position]) {
            is WidgetRow.SectionHeader -> buildHeaderView(row)
            is WidgetRow.Task -> buildTaskView(row.item)
        }
    }

    private fun buildHeaderView(row: WidgetRow.SectionHeader): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_section_header)
        views.setTextViewText(R.id.section_header_text, row.label)
        views.setTextColor(R.id.section_header_text, theme.sectionHeaderText)
        views.setInt(R.id.section_header_text, "setBackgroundColor", theme.sectionHeaderBg)
        return views
    }

    private fun buildTaskView(item: TaskItem): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_item)
        views.setTextViewText(R.id.item_task_name, item.title)
        views.setTextViewText(R.id.item_task_date, item.dateLabel)
        views.setTextColor(R.id.item_task_name, theme.taskText)
        views.setTextColor(R.id.item_task_date, theme.dateText)
        views.setInt(R.id.item_root, "setBackgroundColor", theme.background)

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
    override fun getViewTypeCount(): Int = 2
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = true

    /**
     * Buckets already-chronologically-sorted tasks into labeled sections,
     * emitting a header row only when a bucket actually contains an event.
     */
    private fun buildRows(tasks: List<TaskItem>): MutableList<WidgetRow> {
        val boundaries = computeBoundaries()
        val rows = mutableListOf<WidgetRow>()
        var lastSection: Section? = null
        for (task in tasks) {
            val section = sectionFor(task.beginMillis, boundaries)
            if (section != lastSection) {
                rows.add(WidgetRow.SectionHeader(section.label))
                lastSection = section
            }
            rows.add(WidgetRow.Task(task))
        }
        return rows
    }

    private fun sectionFor(beginMillis: Long, b: SectionBoundaries): Section = when {
        beginMillis < b.todayEnd -> Section.TODAY
        beginMillis < b.tomorrowEnd -> Section.TOMORROW
        beginMillis < b.thisWeekEnd -> Section.THIS_WEEK
        beginMillis < b.nextWeekEnd -> Section.NEXT_WEEK
        beginMillis < b.thisMonthEnd -> Section.THIS_MONTH
        beginMillis < b.nextMonthEnd -> Section.NEXT_MONTH
        beginMillis < b.soonEnd -> Section.SOON
        beginMillis < b.thisYearEnd -> Section.THIS_YEAR
        beginMillis < b.nextYearEnd -> Section.NEXT_YEAR
        beginMillis < b.laterEnd -> Section.LATER
        else -> Section.FAR_AWAY
    }

    /** Start-of-day `daysFromNow` days from today. */
    private fun startOfDayPlusDays(daysFromNow: Int): Long =
        (Calendar.getInstance().clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, daysFromNow)
        }.timeInMillis

    /** Start of the locale week, `weeksFromNow` weeks from the current week. */
    private fun startOfWeekPlusWeeks(weeksFromNow: Int): Long =
        (Calendar.getInstance().clone() as Calendar).apply {
            set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.WEEK_OF_YEAR, weeksFromNow)
        }.timeInMillis

    /** Start of the 1st of the month, `monthsFromNow` months from the current month. */
    private fun startOfMonthPlusMonths(monthsFromNow: Int): Long =
        (Calendar.getInstance().clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, monthsFromNow)
        }.timeInMillis

    /** Start of Jan 1st, `yearsFromNow` calendar years from the current year. */
    private fun startOfYearPlusYears(yearsFromNow: Int): Long =
        (Calendar.getInstance().clone() as Calendar).apply {
            set(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.YEAR, yearsFromNow)
        }.timeInMillis

    /**
     * Boundaries are computed as a chain, each clamped to be no earlier than
     * the previous one -- calendar-week/month/year starts don't line up with
     * "N days/weeks/months from now", so e.g. "next week" could otherwise
     * start before "this week" ends near a month/year rollover.
     */
    private fun computeBoundaries(): SectionBoundaries {
        val todayEnd = startOfDayPlusDays(1)
        val tomorrowEnd = maxOf(startOfDayPlusDays(2), todayEnd)
        val thisWeekEnd = maxOf(startOfWeekPlusWeeks(1), tomorrowEnd)
        val nextWeekEnd = maxOf(startOfWeekPlusWeeks(2), thisWeekEnd)
        val thisMonthEnd = maxOf(startOfMonthPlusMonths(1), nextWeekEnd)
        val nextMonthEnd = maxOf(startOfMonthPlusMonths(2), thisMonthEnd)
        // "Soon" = the 3 months after "Next Month".
        val soonEnd = maxOf(startOfMonthPlusMonths(5), nextMonthEnd)
        val thisYearEnd = maxOf(startOfYearPlusYears(1), soonEnd)
        val nextYearEnd = maxOf(startOfYearPlusYears(2), thisYearEnd)
        // "Later" = up to 3 years from now; anything beyond is "Far Away".
        val laterEnd = maxOf(
            (Calendar.getInstance().clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.YEAR, 3)
            }.timeInMillis,
            nextYearEnd,
        )

        return SectionBoundaries(
            todayEnd, tomorrowEnd, thisWeekEnd, nextWeekEnd, thisMonthEnd,
            nextMonthEnd, soonEnd, thisYearEnd, nextYearEnd, laterEnd,
        )
    }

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
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.ORIGINAL_ID,
            CalendarContract.Instances.ORIGINAL_SYNC_ID,
            SYNC_ID_COLUMN
        )
        // Recurring events produce one Instances row per occurrence. Keep only
        // the earliest upcoming one of each series so a repeating task isn't
        // listed once per future occurrence.
        val seenSeries = mutableSetOf<String>()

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
                val endIdx = it.getColumnIndex(CalendarContract.Instances.END)
                val allDayIdx = it.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val calendarIdIdx = it.getColumnIndex(CalendarContract.Instances.CALENDAR_ID)
                val eventIdIdx = it.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val originalIdIdx = it.getColumnIndex(CalendarContract.Instances.ORIGINAL_ID)
                val originalSyncIdIdx =
                    it.getColumnIndex(CalendarContract.Instances.ORIGINAL_SYNC_ID)
                val syncIdIdx = it.getColumnIndex(SYNC_ID_COLUMN)

                val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
                val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
                // All-day events are stored as UTC-midnight-aligned timestamps
                // representing a "floating" calendar date -- they must be read
                // back in UTC, not the local timezone, or the date can roll
                // over by a day (e.g. an event ending at UTC midnight reads as
                // the next day in any timezone ahead of UTC).
                val allDayDateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val utcCalendar = { millis: Long ->
                    Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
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
                    val end = it.getLong(endIdx)
                    val isAllDay = it.getInt(allDayIdx) != 0

                    val eventCal = Calendar.getInstance().apply { timeInMillis = begin }
                    val endCal = Calendar.getInstance().apply { timeInMillis = end }

                    // All-day END is exclusive and UTC-midnight-aligned, so a
                    // single-day all-day event has end == begin + 1 day.
                    // Timed events span multiple days when begin and end
                    // fall on different local calendar days.
                    val isMultiDay = if (isAllDay) {
                        end - begin > 24 * 60 * 60 * 1000L
                    } else {
                        eventCal.get(Calendar.YEAR) != endCal.get(Calendar.YEAR) ||
                            eventCal.get(Calendar.DAY_OF_YEAR) != endCal.get(Calendar.DAY_OF_YEAR)
                    }

                    val dateLabel = when {
                        isAllDay && isMultiDay -> {
                            // END is exclusive, so the last actual day is end - 1ms.
                            val lastDay = allDayDateFormat.format(utcCalendar(end - 1).time)
                            // Stacked on two lines (rather than a single wide
                            // "a - b" line) so the task name keeps its room.
                            "${allDayDateFormat.format(utcCalendar(begin).time)}\n$lastDay"
                        }
                        isAllDay -> allDayDateFormat.format(utcCalendar(begin).time)
                        isMultiDay ->
                            "${dateFormat.format(eventCal.time)}, ${timeFormat.format(eventCal.time)}" +
                                "\n${dateFormat.format(endCal.time)}, ${timeFormat.format(endCal.time)}"
                        end == begin ->
                            "${dateFormat.format(eventCal.time)}\n${timeFormat.format(eventCal.time)}"
                        else ->
                            "${dateFormat.format(eventCal.time)}\n" +
                                "${timeFormat.format(eventCal.time)} - ${timeFormat.format(endCal.time)}"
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
     *   "holiday", or the Hebrew root "חג" (as in "חגים בישראל"), covering
     *   holiday calendars from other providers or renamed calendars whose
     *   account name doesn't match the pattern above.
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
                            displayName?.contains("holiday", ignoreCase = true) == true ||
                            displayName?.contains("חג", ignoreCase = true) == true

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
