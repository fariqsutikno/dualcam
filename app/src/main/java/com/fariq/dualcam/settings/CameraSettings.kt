package com.fariq.dualcam.settings

import android.content.Context

enum class TimerChoice(val seconds: Int) { OFF(0), THREE(3), TEN(10) }

fun parseTimerChoice(stored: Any?): TimerChoice =
    TimerChoice.entries.firstOrNull { it.seconds == stored } ?: TimerChoice.OFF

fun parseGridOn(stored: Any?): Boolean = stored as? Boolean ?: false

fun parsePreRollOn(stored: Any?): Boolean = stored as? Boolean ?: false

/** Satu-satunya pemakai SharedPreferences. Hanya grid, timer, dan rekam mundur yang disimpan. */
class CameraSettings(context: Context) {
    private val preferences = context.getSharedPreferences("camera", Context.MODE_PRIVATE)

    // Lewat all, karena getInt melempar kalau jenis yang tersimpan lain
    var isGridOn: Boolean
        get() = parseGridOn(preferences.all[KEY_GRID])
        set(value) = preferences.edit().putBoolean(KEY_GRID, value).apply()

    var timer: TimerChoice
        get() = parseTimerChoice(preferences.all[KEY_TIMER])
        set(value) = preferences.edit().putInt(KEY_TIMER, value.seconds).apply()

    var isPreRollOn: Boolean
        get() = parsePreRollOn(preferences.all[KEY_PRE_ROLL])
        set(value) = preferences.edit().putBoolean(KEY_PRE_ROLL, value).apply()

    private companion object {
        const val KEY_PRE_ROLL = "pre_roll"
        const val KEY_GRID = "grid"
        const val KEY_TIMER = "timer_seconds"
    }
}
