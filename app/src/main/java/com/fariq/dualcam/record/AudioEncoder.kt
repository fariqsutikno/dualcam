package com.fariq.dualcam.record

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import com.fariq.dualcam.Config
import com.fariq.dualcam.R
import kotlin.concurrent.thread

/** Satu mikrofon, hasil AAC-nya ditulis ke semua file. */
@SuppressLint("MissingPermission") // izin sudah dicek di MainActivity
class AudioEncoder(
    private val context: Context,
    private val writers: List<Mp4Writer>,
    private val onFailure: (Throwable) -> Unit,
) {
    private val bufferSize = maxOf(
        AudioRecord.getMinBufferSize(
            Config.AUDIO_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        ),
        MIN_BUFFER_BYTES,
    )
    private val record = AudioRecord(
        MediaRecorder.AudioSource.CAMCORDER, Config.AUDIO_SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize * 2,
    )
    private val codec: MediaCodec
    private var drainThread: Thread? = null
    @Volatile private var isRunning = false
    private var lastPtsUs = 0L

    init {
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { context.getString(R.string.microphone_unavailable) }
            codec = createCodec()
        } catch (e: Exception) {
            record.release()
            throw e
        }
    }

    private fun createCodec() = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, Config.AUDIO_SAMPLE_RATE, 1)
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        format.setInteger(MediaFormat.KEY_BIT_RATE, Config.AUDIO_BITRATE)
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, bufferSize)
        configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    }
    fun start() {
        codec.start()
        record.startRecording()
        check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
            context.getString(R.string.microphone_unavailable)
        }
        isRunning = true
        drainThread = thread(name = "audio") {
            try {
                encodeUntilStopped()
            } catch (e: Throwable) {
                onFailure(e)
            }
        }
    }

    private fun encodeUntilStopped() {
        val pcm = ByteArray(PCM_CHUNK_BYTES)
        while (isRunning) {
            val read = record.read(pcm, 0, pcm.size)
            // Tanpa audio, penulis menahan semua video di memori; lebih baik berhenti
            check(read >= 0) { context.getString(R.string.microphone_read_failed, read) }
            if (read > 0) feed(pcm, read, 0)
            output(0)
        }
        feed(pcm, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        var tries = 0
        while (!output(CODEC_TIMEOUT_US) && tries++ < MAX_DRAINS_AFTER_STOP) Unit
    }

    private fun feed(pcm: ByteArray, length: Int, flags: Int) {
        val index = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
        if (index < 0) return
        codec.getInputBuffer(index)?.apply { clear(); put(pcm, 0, length) }
        val durationUs = length / 2 * 1_000_000L / Config.AUDIO_SAMPLE_RATE
        lastPtsUs = maxOf(lastPtsUs + 1, System.nanoTime() / 1000 - durationUs)
        codec.queueInputBuffer(index, 0, length, lastPtsUs, flags)
    }

    private fun output(timeoutUs: Long): Boolean = codec.drain(
        timeoutUs,
        { format -> forEachWriter { it.addTrack(Track.AUDIO, format) } },
        { data, info -> forEachWriter { it.write(Track.AUDIO, data, info) } },
    )

    // Penulis yang gagal tidak boleh membuat pasangannya kehilangan sample
    private fun forEachWriter(write: (Mp4Writer) -> Unit) = writers.forEach {
        try { write(it) } catch (e: Throwable) { onFailure(e) }
    }

    fun stop() {
        isRunning = false
        drainThread?.join()
        // Melempar kalau belum sempat mulai; pelepasan di bawah tetap harus jalan
        runCatching { record.stop() }
        runCatching { codec.stop() }
        record.release()
        codec.release()
    }

    private companion object {
        const val MIN_BUFFER_BYTES = 8192
        const val PCM_CHUNK_BYTES = 4096
        const val CODEC_TIMEOUT_US = 10_000L
        const val MAX_DRAINS_AFTER_STOP = 100
    }
}
