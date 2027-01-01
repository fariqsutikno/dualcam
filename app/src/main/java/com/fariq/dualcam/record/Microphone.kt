package com.fariq.dualcam.record

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.fariq.dualcam.Config
import java.util.concurrent.Executor

private const val LOG_TAG = "Microphone"
private const val MIN_BUFFER_BYTES = 8192

internal fun microphoneBufferBytes() = maxOf(
    AudioRecord.getMinBufferSize(
        Config.AUDIO_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
    ),
    MIN_BUFFER_BYTES,
)

@SuppressLint("MissingPermission") // izin sudah dicek di MainActivity
internal fun openMicrophone(): AudioRecord {
    val record = AudioRecord(
        MediaRecorder.AudioSource.CAMCORDER, Config.AUDIO_SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, microphoneBufferBytes() * 2,
    )
    if (record.state != AudioRecord.STATE_INITIALIZED) {
        record.release()
        throw MicrophoneFailure("AudioRecord tidak siap")
    }
    return record
}

internal fun AudioRecord.startOrThrow() {
    startRecording()
    if (recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicrophoneFailure("AudioRecord tidak mulai merekam")
}

/**
 * Membuka mikrofon sebelum REKAM ditekan. Membukanya saat itu membuat sistem sibuk sekitar dua
 * detik dan kamera kehilangan frame di awal video. Suaranya tidak pernah dibaca.
 */
class MicrophoneWarmup(private val worker: Executor) {
    private var isWanted = false
    private var record: AudioRecord? = null // hanya disentuh di worker

    /** Hanya untuk thread utama. Aman dipanggil berulang. */
    fun update(shouldBeOpen: Boolean) {
        if (shouldBeOpen == isWanted) return
        isWanted = shouldBeOpen
        worker.execute { if (shouldBeOpen) open() else close() }
    }

    private fun open() {
        try {
            record = openMicrophone()
            record?.startOrThrow()
        } catch (e: Exception) {
            // Rekaman membuka mikrofonnya sendiri dan akan mengabarkan kalau memang gagal
            Log.w(LOG_TAG, "Mikrofon tidak bisa dibuka lebih awal", e)
            close()
        }
    }

    private fun close() {
        record?.release()
        record = null
    }
}
