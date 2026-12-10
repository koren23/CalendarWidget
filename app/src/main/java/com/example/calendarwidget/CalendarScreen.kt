package com.example.calendarwidget

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Month header, weekday names, the grid, and the selected day's task list. */
class CalendarScreen(context: Context) : LinearLayout(context) {

    private val month = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }
    private var selectedDay = julianDay(Calendar.getInstance())

    private var events: List<Event> = emptyList()
    private var colors: Map<String, Int> = emptyMap()

    private val density = resources.displayMetrics.density
    private val monthTitle = TextView(context).apply {
        textSize = 18f
        gravity = Gravity.CENTER
    }
    private val monthView = MonthView(context)
    private val dayList = LinearLayout(context).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL

        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(arrowButton("<", -1))
        header.addView(monthTitle, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        header.addView(arrowButton(">", 1))
        addView(header)
        addView(weekdayRow())
        addView(monthView)
        addView(dayList)

        monthView.onDayClick = {
            selectedDay = it
            render()
        }
    }

    /** Re-reads the shown month from the device calendar. */
    fun reload() {
        val dayCount = month.getActualMaximum(Calendar.DAY_OF_MONTH)
        val firstDay = julianDay(month)
        val lastDay = firstDay + dayCount - 1

        // One day of padding on each side: all-day events are stored in UTC.
        val start = (month.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
        val end = (month.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, dayCount + 1) }

        events = EventRepository.load(context, start.timeInMillis, end.timeInMillis)
            .filter { it.endDay >= firstDay && it.startDay <= lastDay }
        colors = assignColors(events, firstDay, lastDay)

        if (selectedDay !in firstDay..lastDay) {
            val today = julianDay(Calendar.getInstance())
            selectedDay = if (today in firstDay..lastDay) today else firstDay
        }
        render()
    }

    private fun render() {
        val dayCount = month.getActualMaximum(Calendar.DAY_OF_MONTH)
        val firstDay = julianDay(month)
        val days = (0 until dayCount).map { offset ->
            val day = firstDay + offset
            val bands = eventsOn(day).map { MonthView.Band(it.title, colors.getValue(it.title)) }
            MonthView.Day(day, offset + 1, bands)
        }
        val leadingBlanks = (month.get(Calendar.DAY_OF_WEEK) - month.firstDayOfWeek + 7) % 7

        monthTitle.text = SimpleDateFormat("LLLL yyyy", Locale.getDefault()).format(month.time)
        monthView.show(days, leadingBlanks, julianDay(Calendar.getInstance()), selectedDay)
        renderDayList(firstDay)
    }

    private fun renderDayList(firstDay: Int) {
        dayList.removeAllViews()

        val date = (month.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, selectedDay - firstDay)
        }
        dayList.addView(TextView(context).apply {
            text = SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(date.time)
            textSize = 16f
            setPadding(0, dp(16), 0, dp(4))
        })

        val dayEvents = eventsOn(selectedDay)
        if (dayEvents.isEmpty()) {
            dayList.addView(TextView(context).apply { text = context.getString(R.string.no_tasks) })
            return
        }

        val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
        dayEvents.forEach { event ->
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val swatch = View(context).apply { setBackgroundColor(colors.getValue(event.title)) }
            row.addView(swatch, LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(10) })

            val time = if (event.isAllDay) {
                context.getString(R.string.all_day)
            } else {
                timeFormat.format(Date(event.beginMillis)) + " - " +
                    timeFormat.format(Date(event.endMillis))
            }
            row.addView(TextView(context).apply { text = "${event.title}\n$time" })
            dayList.addView(row)
        }
    }

    private fun eventsOn(day: Int) = events.filter { day in it.startDay..it.endDay }

    /**
     * One color per title. Each title starts from a color derived from its
     * name (so it tends to stay the same between months) and moves on if that
     * color is taken. Once the palette runs out, colors repeat, but still not
     * between tasks sharing a day.
     */
    private fun assignColors(events: List<Event>, firstDay: Int, lastDay: Int): Map<String, Int> {
        val daysByTitle = events.groupBy { it.title }.mapValues { (_, list) ->
            list.flatMap { maxOf(it.startDay, firstDay)..minOf(it.endDay, lastDay) }.toSet()
        }

        val assigned = mutableMapOf<String, Int>()
        daysByTitle.forEach { (title, days) ->
            val preferred = Math.floorMod(title.hashCode(), PALETTE.size)
            val candidates = PALETTE.indices.map { PALETTE[(preferred + it) % PALETTE.size] }
            val sameDay = assigned.filterKeys { other ->
                daysByTitle.getValue(other).any { it in days }
            }.values.toSet()

            assigned[title] = candidates.firstOrNull { it !in assigned.values }
                ?: candidates.firstOrNull { it !in sameDay }
                ?: candidates.first()
        }
        return assigned
    }

    private fun arrowButton(label: String, step: Int) = Button(context).apply {
        text = label
        layoutParams = LayoutParams(dp(56), LayoutParams.WRAP_CONTENT)
        setOnClickListener {
            month.add(Calendar.MONTH, step)
            reload()
        }
    }

    private fun weekdayRow(): LinearLayout {
        val row = LinearLayout(context)
        val format = SimpleDateFormat("EEE", Locale.getDefault())
        val day = Calendar.getInstance().apply { set(Calendar.DAY_OF_WEEK, firstDayOfWeek) }
        repeat(7) {
            row.addView(
                TextView(context).apply {
                    text = format.format(day.time)
                    gravity = Gravity.CENTER
                    textSize = 12f
                },
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            )
            day.add(Calendar.DAY_OF_MONTH, 1)
        }
        return row
    }

    private fun dp(value: Int) = (value * density).toInt()

    /** The Julian day of the calendar's local date, as used by Instances.START_DAY. */
    private fun julianDay(calendar: Calendar): Int {
        val noon = (calendar.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 12) }
        val millis = noon.timeInMillis
        val localMillis = millis + TimeZone.getDefault().getOffset(millis)
        return Math.floorDiv(localMillis, 86_400_000L).toInt() + EPOCH_JULIAN_DAY
    }

    companion object {
        private const val EPOCH_JULIAN_DAY = 2440588

        // Dark enough for white text.
        private val PALETTE = listOf(
            "#D32F2F", "#1976D2", "#388E3C", "#E65100", "#7B1FA2", "#00838F",
            "#C2185B", "#5D4037", "#303F9F", "#827717", "#455A64", "#00695C"
        ).map { Color.parseColor(it) }
    }
}
