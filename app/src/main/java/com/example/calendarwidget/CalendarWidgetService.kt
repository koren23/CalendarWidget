package com.example.calendarwidget

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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
        val startMillis = System.currentTimeMillis()
        val endCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, daysAhead) }

        val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())

        return EventRepository.load(context, startMillis, endCal.timeInMillis)
            .map { event ->
                val begin = Date(event.beginMillis)
                val dateLabel = if (event.isAllDay) {
                    dateFormat.format(begin)
                } else {
                    "${dateFormat.format(begin)}, ${timeFormat.format(begin)}"
                }
                TaskItem(event.title, dateLabel, event.beginMillis)
            }
            .toMutableList()
    }
}
