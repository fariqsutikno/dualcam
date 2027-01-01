package com.fariq.dualcam.ui

private const val TICK_MS = 1_000L

enum class Shutter { RECORD, PHOTO }

/** Hitung mundur sebelum rekam atau foto. Penjadwalnya disuntik supaya bisa diuji tanpa Android. */
class Countdown(
    private val schedule: (Runnable, delayMs: Long) -> Unit,
    private val unschedule: (Runnable) -> Unit,
    /** null kalau hitungan selesai atau dibatalkan. */
    private val onSecondsLeft: (Int?) -> Unit,
) {
    /** Tombol yang sedang dihitung mundur. */
    var pending: Shutter? = null
        private set
    private var tick: Runnable? = null

    fun start(shutter: Shutter, seconds: Int, onDone: () -> Unit) {
        cancel()
        pending = shutter
        count(seconds, onDone)
    }

    fun cancel() {
        if (pending == null) return
        tick?.let(unschedule)
        finish()
    }

    private fun count(secondsLeft: Int, onDone: () -> Unit) {
        if (secondsLeft == 0) {
            finish()
            return onDone()
        }
        onSecondsLeft(secondsLeft)
        tick = Runnable { count(secondsLeft - 1, onDone) }.also { schedule(it, TICK_MS) }
    }

    private fun finish() {
        pending = null
        tick = null
        onSecondsLeft(null)
    }
}
