package com.fariq.dualcam.record

import java.util.concurrent.Executor

enum class RecordingState { IDLE, STARTING, RECORDING, STOPPING }

data class SaveReport(val landscapeSaved: Boolean, val portraitSaved: Boolean)

typealias StopRecording = () -> SaveReport

/**
 * Urutan mulai dan berhenti di luar thread utama. [start], [stop], dan [state] hanya untuk thread
 * utama; callback onFailure milik rekaman boleh dipanggil dari thread mana pun.
 */
class RecordingSession(
    private val worker: Executor,
    private val main: Executor,
    private val startRecording: (onFailure: (Throwable) -> Unit) -> StopRecording,
    private val onStateChanged: (RecordingState) -> Unit,
    /** Laporan null berarti gagal sebelum rekaman dimulai. */
    private val onFinished: (SaveReport?, Throwable?) -> Unit,
) {
    // Satu objek per rekaman, supaya kabar dari rekaman lama bisa dikenali
    private class Recording {
        var stopRecording: StopRecording? = null // hanya disentuh di worker
        var failure: Throwable? = null // hanya disentuh di main
    }

    var state = RecordingState.IDLE
        private set
    private var current: Recording? = null

    fun start() {
        if (state != RecordingState.IDLE) return
        val recording = Recording().also { current = it }
        moveTo(RecordingState.STARTING)
        worker.execute {
            try {
                recording.stopRecording = startRecording { error -> main.execute { fail(recording, error) } }
                main.execute {
                    if (current === recording && state == RecordingState.STARTING) moveTo(RecordingState.RECORDING)
                }
            } catch (e: Throwable) {
                main.execute { finish(null, recording.failure ?: e) }
            }
        }
    }

    fun stop() {
        val recording = current ?: return
        if (state == RecordingState.STOPPING) return
        moveTo(RecordingState.STOPPING)
        // Diantrekan sekarang juga, walaupun masih STARTING: tugas worker berikutnya (misalnya
        // pemulihan dari activity baru) tidak boleh menyelip sebelum rekaman ini ditutup
        worker.execute {
            val stopRecording = recording.stopRecording ?: return@execute // gagal mulai
            val stopped = runCatching(stopRecording)
            main.execute {
                finish(
                    stopped.getOrDefault(SaveReport(landscapeSaved = false, portraitSaved = false)),
                    recording.failure ?: stopped.exceptionOrNull(),
                )
            }
        }
    }

    private fun fail(recording: Recording, error: Throwable) {
        if (current !== recording || recording.failure != null) return
        recording.failure = error
        stop()
    }

    private fun finish(report: SaveReport?, error: Throwable?) {
        current = null
        moveTo(RecordingState.IDLE)
        onFinished(report, error)
    }

    private fun moveTo(next: RecordingState) {
        state = next
        onStateChanged(next)
    }
}
