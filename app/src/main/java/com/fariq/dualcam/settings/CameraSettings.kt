package com.fariq.dualcam.settings

import android.content.Context
import com.fariq.dualcam.Config
import com.fariq.dualcam.MAX_WATERMARK_LENGTH
import com.fariq.dualcam.StampCorner
import com.fariq.dualcam.camera.FpsChoice

enum class TimerChoice(val seconds: Int) { OFF(0), THREE(3), TEN(10) }

/** Yang dilakukan tombol besar di tengah. */
enum class ShootMode { PHOTO, VIDEO }

fun parseShootMode(stored: Any?): ShootMode = ShootMode.entries.firstOrNull { it.name == stored } ?: ShootMode.VIDEO

fun parseTimerChoice(stored: Any?): TimerChoice =
    TimerChoice.entries.firstOrNull { it.seconds == stored } ?: TimerChoice.OFF

fun parseGridOn(stored: Any?): Boolean = stored as? Boolean ?: false

fun parsePreRollOn(stored: Any?): Boolean = stored as? Boolean ?: false

fun parseTimestampOn(stored: Any?): Boolean = stored as? Boolean ?: false

// Satu baris saja, juga kalau yang ditempel berisi baris baru
fun parseWatermarkText(stored: Any?): String =
    (stored as? String).orEmpty().replace('\n', ' ').trim().take(MAX_WATERMARK_LENGTH).trim()

fun parseStampCorner(stored: Any?): StampCorner =
    StampCorner.entries.firstOrNull { it.name == stored } ?: StampCorner.BOTTOM_LEFT

fun parseEconomyOn(stored: Any?): Boolean = stored as? Boolean ?: false

// Versi lama selalu menyimpan angka, jadi kunci yang kosong berarti belum pernah disetel
fun parseFps(stored: Any?) = FpsChoice(Config.FPS_CHOICES.firstOrNull { it == stored })

/** Satu-satunya pemakai SharedPreferences. Hanya grid, timer, mode, rekam mundur, fps, tanggal, watermark, dan hemat yang disimpan. */
class CameraSettings(context: Context) {
    private val preferences = context.getSharedPreferences("camera", Context.MODE_PRIVATE)

    // Lewat all, karena getInt melempar kalau jenis yang tersimpan lain
    var isGridOn: Boolean
        get() = parseGridOn(preferences.all[KEY_GRID])
        set(value) = preferences.edit().putBoolean(KEY_GRID, value).apply()

    var timer: TimerChoice
        get() = parseTimerChoice(preferences.all[KEY_TIMER])
        set(value) = preferences.edit().putInt(KEY_TIMER, value.seconds).apply()

    var shootMode: ShootMode
        get() = parseShootMode(preferences.all[KEY_SHOOT_MODE])
        set(value) = preferences.edit().putString(KEY_SHOOT_MODE, value.name).apply()

    var isPreRollOn: Boolean
        get() = parsePreRollOn(preferences.all[KEY_PRE_ROLL])
        set(value) = preferences.edit().putBoolean(KEY_PRE_ROLL, value).apply()

    var isTimestampOn: Boolean
        get() = parseTimestampOn(preferences.all[KEY_TIMESTAMP])
        set(value) = preferences.edit().putBoolean(KEY_TIMESTAMP, value).apply()

    var watermarkText: String
        get() = parseWatermarkText(preferences.all[KEY_WATERMARK])
        set(value) = preferences.edit().putString(KEY_WATERMARK, value).apply()

    var watermarkCorner: StampCorner
        get() = parseStampCorner(preferences.all[KEY_WATERMARK_CORNER])
        set(value) = preferences.edit().putString(KEY_WATERMARK_CORNER, value.name).apply()

    var isEconomyOn: Boolean
        get() = parseEconomyOn(preferences.all[KEY_ECONOMY])
        set(value) = preferences.edit().putBoolean(KEY_ECONOMY, value).apply()

    var fps: FpsChoice
        get() = parseFps(preferences.all[KEY_FPS])
        set(value) {
            val fixed = value.fixedFps
            preferences.edit().run { if (fixed == null) remove(KEY_FPS) else putInt(KEY_FPS, fixed) }.apply()
        }

    private companion object {
        const val KEY_FPS = "fps"
        const val KEY_SHOOT_MODE = "shoot_mode"
        const val KEY_ECONOMY = "economy"
        const val KEY_WATERMARK = "watermark"
        const val KEY_WATERMARK_CORNER = "watermark_corner"
        const val KEY_TIMESTAMP = "timestamp"
        const val KEY_PRE_ROLL = "pre_roll"
        const val KEY_GRID = "grid"
        const val KEY_TIMER = "timer_seconds"
    }
}
