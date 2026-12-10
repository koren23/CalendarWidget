package com.example.calendarwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class TaskWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == AppWidgetManager.ACTION_APPWIDGET_UPDATE) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val ids = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
                ?: appWidgetManager.getAppWidgetIds(
                    android.content.ComponentName(context, TaskWidgetProvider::class.java)
                )
            appWidgetManager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list_view)
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetUpdateWorker.enqueuePeriodic(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetUpdateWorker.cancel(context)
    }

    companion object {
        fun refreshAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = android.content.ComponentName(context, TaskWidgetProvider::class.java)
            val ids = appWidgetManager.getAppWidgetIds(componentName)
            if (ids.isEmpty()) return
            appWidgetManager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list_view)
            val intent = Intent(context, TaskWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }

        // Unlike refreshAllWidgets(), which only re-notifies the list adapter,
        // this rebuilds each widget's full container RemoteViews so a theme
        // change (background/title colors) actually takes effect.
        fun applyThemeToAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = android.content.ComponentName(context, TaskWidgetProvider::class.java)
            val ids = appWidgetManager.getAppWidgetIds(componentName)
            if (ids.isEmpty()) return
            for (id in ids) {
                updateWidget(context, appWidgetManager, id)
            }
            appWidgetManager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list_view)
        }

        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val intent = Intent(context, CalendarWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            intent.data = android.net.Uri.parse(intent.toUri(Intent.URI_INTENT_SCHEME))

            val theme = WidgetPrefs.getTheme(context)

            val views = RemoteViews(context.packageName, R.layout.widget_layout)
            views.setInt(R.id.widget_root, "setBackgroundColor", theme.background)
            views.setInt(R.id.widget_title, "setBackgroundColor", theme.headerBg)
            views.setTextColor(R.id.widget_title, theme.taskText)
            views.setInt(R.id.widget_list_view, "setBackgroundColor", theme.background)
            views.setInt(android.R.id.empty, "setBackgroundColor", theme.background)
            views.setTextColor(R.id.empty_text, theme.taskText)
            views.setRemoteAdapter(R.id.widget_list_view, intent)
            views.setEmptyView(R.id.widget_list_view, android.R.id.empty)

            // Tapping the header reloads the tasks and opens Google Calendar.
            // This goes through an activity because Android restricts starting
            // another app from a broadcast receiver.
            views.setOnClickPendingIntent(
                R.id.widget_title,
                android.app.PendingIntent.getActivity(
                    context,
                    1,
                    Intent(context, OpenCalendarActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    },
                    android.app.PendingIntent.FLAG_IMMUTABLE or
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT
                )
            )

            // Each row supplies its own "fill-in" intent (with the event's day
            // as data) in CalendarRemoteViewsFactory.getViewAt(); this template
            // is what actually launches it when a row is tapped.
            val clickIntentTemplate = Intent(Intent.ACTION_VIEW).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            // FLAG_MUTABLE is required here: Android needs to merge each row's
            // fill-in intent (set in CalendarRemoteViewsFactory) into this
            // template at click time, which isn't possible on an immutable one.
            //
            // On Android 14+ (target SDK 34), a mutable PendingIntent wrapping an
            // implicit intent (ACTION_VIEW with no explicit component, as used
            // here to open whichever app handles the calendar day) is blocked
            // unless FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT is also set. This is safe
            // in our case because the "unsafe" part Android is guarding against
            // is a malicious app substituting extras into a mutable PendingIntent
            // it doesn't own — here the fill-in intents only ever come from our
            // own CalendarRemoteViewsFactory, so there's nothing to exploit.
            val clickPendingIntent = android.app.PendingIntent.getActivity(
                context,
                0,
                clickIntentTemplate,
                android.app.PendingIntent.FLAG_MUTABLE or
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                    android.app.PendingIntent.FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT
            )
            views.setPendingIntentTemplate(R.id.widget_list_view, clickPendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
