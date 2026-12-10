package com.example.calendarwidget

import android.content.Context

/**
 * Which accounts the user unchecked. The unchecked ones are stored, so a
 * newly added account shows up by default.
 */
object AccountPrefs {

    private const val FILE = "settings"
    private const val KEY_HIDDEN = "hidden_accounts"

    fun hidden(context: Context): Set<String> =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getStringSet(KEY_HIDDEN, emptySet())
            .orEmpty()
            .toSet()

    fun setShown(context: Context, account: String, shown: Boolean) {
        val updated = if (shown) hidden(context) - account else hidden(context) + account
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_HIDDEN, updated)
            .apply()
    }
}
