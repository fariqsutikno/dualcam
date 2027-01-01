package com.fariq.dualcam.record

import java.util.concurrent.Executor

// Supaya encoder tidak dibuka-tutup selagi HP masih diputar
private const val SETTLE_MS = 500L

/**
 * Menjaga satu perekam siaga yang cocok dengan target yang diinginkan. [update], [handOver], dan
 * [retry] hanya untuk thread utama; perekamnya sendiri hanya disentuh di [worker].
 *
 * @param K semua yang menentukan encoder; berubah berarti perekam siaga dibuat ulang.
 * @param onFailure dipanggil paling banyak sekali. Setelah gagal, siaga diam sampai [retry].
 */
class Standby<K : Any, R : Any>(
    private val worker: Executor,
    private val main: Executor,
    private val schedule: (Runnable, delayMs: Long) -> Unit,
    private val unschedule: (Runnable) -> Unit,
    private val startRecorder: (K, RecordingClock, onFailure: (Throwable) -> Unit) -> R,
    private val stopRecorder: (R) -> Unit,
    private val onRunningChanged: (isRunning: Boolean) -> Unit,
    private val onFailure: (Throwable) -> Unit,
) {
    // Satu objek per percobaan, supaya kabar dari yang sudah dibuang bisa dikenali
    private class Attempt {
        val clock = RecordingClock()
    }

    private var target: K? = null
    private var pendingStart: Runnable? = null
    private var attempt: Attempt? = null
    private var isRunning = false
    private var isBlocked = false
    private var hasReportedFailure = false
    private var prepared: R? = null // hanya disentuh di worker

    /** null berarti siaga tidak boleh menyala. Aman dipanggil berulang. */
    fun update(wanted: K?) {
        val next = wanted.takeUnless { isBlocked }
        if (next == target) return
        discard()
        target = next ?: return
        pendingStart = Runnable { begin(next) }.also { schedule(it, SETTLE_MS) }
    }

    fun retry() {
        isBlocked = false
    }

    /**
     * Saat REKAM. Perekam yang sedang atau sudah siap tidak dibuang, melainkan diambil lewat [take].
     *
     * @return jam milik perekam itu, atau null kalau tidak ada yang disiapkan.
     */
    fun handOver(): RecordingClock? {
        val clock = attempt?.clock
        attempt = null
        discard()
        return clock
    }

    /** Hanya di [worker]. */
    fun take(): R? = prepared.also { prepared = null }

    private fun begin(wanted: K) {
        val current = Attempt().also { attempt = it }
        worker.execute {
            try {
                prepared = startRecorder(wanted, current.clock) { error -> main.execute { fail(current, error) } }
                main.execute { if (attempt === current) showRunning(true) }
            } catch (e: Throwable) {
                main.execute { fail(current, e) }
            }
        }
    }

    private fun discard() {
        pendingStart?.let(unschedule)
        pendingStart = null
        target = null
        if (attempt != null) {
            attempt = null
            worker.execute { take()?.let(stopRecorder) }
        }
        showRunning(false)
    }

    private fun fail(failed: Attempt, error: Throwable) {
        if (attempt !== failed) return
        isBlocked = true
        discard()
        if (hasReportedFailure) return
        hasReportedFailure = true
        onFailure(error)
    }

    private fun showRunning(next: Boolean) {
        if (next == isRunning) return
        isRunning = next
        onRunningChanged(next)
    }
}
