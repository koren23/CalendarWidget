package com.example.calendarwidget

import android.content.Context

object WidgetPrefs {
    private const val PREFS_NAME = "widget_prefs"
    private const val KEY_THEME = "selected_theme"

    fun getTheme(context: Context): WidgetTheme {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WidgetTheme.fromId(prefs.getString(KEY_THEME, WidgetTheme.DARK.id))
    }

    fun setTheme(context: Context, theme: WidgetTheme) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, theme.id)
            .apply()
    }
}
