package com.antenehe.jetxcompanion

import android.content.Context
import java.util.Locale

object LiveState {
    private const val PREFS = "jx_live_state"
    private const val KEY_RUNNING = "running"
    private const val KEY_STATUS = "status"
    private const val KEY_CURRENT = "current"
    private const val KEY_AUDIO = "audio"

    fun setRunning(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_RUNNING, value).apply()
        if (!value) {
            prefs(context).edit().remove(KEY_CURRENT).putString(KEY_AUDIO, "stopped").apply()
        }
    }

    fun isRunning(context: Context): Boolean = prefs(context).getBoolean(KEY_RUNNING, false)

    fun setStatus(context: Context, value: String) {
        prefs(context).edit().putString(KEY_STATUS, value).apply()
    }

    fun status(context: Context): String = prefs(context).getString(KEY_STATUS, "").orEmpty()

    fun setCurrent(context: Context, value: Double?) {
        val editor = prefs(context).edit()
        if (value == null) editor.remove(KEY_CURRENT)
        else editor.putString(KEY_CURRENT, String.format(Locale.US, "%.2f", value))
        editor.apply()
    }

    fun setAudio(context: Context, value: String) {
        prefs(context).edit().putString(KEY_AUDIO, value).apply()
    }

    fun line(context: Context): String {
        val current = prefs(context).getString(KEY_CURRENT, null)?.toDoubleOrNull()
        val audio = prefs(context).getString(KEY_AUDIO, "audio pending").orEmpty()
        val now = if (current == null) "LIVE OCR waiting" else "LIVE " + String.format(Locale.US, "%.2f×", current)
        return now + " | " + RangeStore.line(context) + " | " + audio
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
