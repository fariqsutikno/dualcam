package com.fariq.dualcam.record

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import com.fariq.dualcam.Config
import kotlin.concurrent.thread

/** Satu mikrofon, hasil AAC-nya ditulis ke semua file. */
@SuppressLint("MissingPermission") // izin sudah dicek di MainActivity
class AudioEncoder(
    private val sinks: List<SampleSink<MediaFormat>>,
    clock: RecordingClock,
    private val onFailure: (Throwable) -> Unit,
    /** Sistem membisukan mikrofon untuk aplikasi lain, misalnya telepon. */
    private val onSilenced: () -> Unit,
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
    private var endPtsUs = 0L
    private val slicer = PcmSlicer(clock)
    private val silenceWatcher = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            if (configs.any { it.isClientSilenced }) onSilenced()
        }
    }

    init {
        try {
            if (record.state != AudioRecord.STATE_INITIALIZED) throw MicrophoneFailure("AudioRecord tidak siap")
            codec = createCodec()
        } catch (e: Exception) {
            record.release()
            throw e
        }
    }

    private fun createCodec(): MediaCodec {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, Config.AUDIO_SAMPLE_RATE, 1)
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        format.setInteger(MediaFormat.KEY_BIT_RATE, Config.AUDIO_BITRATE)
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, bufferSize)
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (e: Exception) {
            encoder.release()
            throw e
        }
        return encoder
    }

    fun start() {
        codec.start()
        // Dipanggil langsung di thread pemberi kabar; onSilenced hanya meneruskan
        record.registerAudioRecordingCallback(Runnable::run, silenceWatcher)
        record.startRecording()
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            throw MicrophoneFailure("AudioRecord tidak mulai merekam")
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
            // Setelah stop(), read yang kosong atau negatif adalah akhir yang normal
            if (read < 0 && isRunning) throw MicrophoneFailure("AudioRecord.read mengembalikan $read")
            // Saat jeda tidak ada potongan: mikrofon tetap dibaca, isinya dibuang
            if (read > 0) slicer.slice(read, System.nanoTime()).forEach { feed(pcm, it) }
            output(0)
        }
        // Waktu penutup ikut jam rekaman; jam sistem akan memasukkan lamanya jeda ke ekor suara
        feed(pcm, PcmSlice(0, 0, endPtsUs, 0), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        var tries = 0
        while (!output(CODEC_TIMEOUT_US) && tries++ < MAX_DRAINS_AFTER_STOP) Unit
    }

    private fun feed(pcm: ByteArray, slice: PcmSlice, flags: Int = 0) {
        val index = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
        if (index < 0) return
        codec.getInputBuffer(index)?.apply { clear(); put(pcm, slice.fromByte, slice.byteCount) }
        lastPtsUs = maxOf(lastPtsUs + 1, slice.ptsUs)
        endPtsUs = lastPtsUs + slice.durationUs
        codec.queueInputBuffer(index, 0, slice.byteCount, lastPtsUs, flags)
    }

    private fun output(timeoutUs: Long): Boolean = codec.drain(
        timeoutUs,
        { format -> forEachSink { it.addTrack(Track.AUDIO, format) } },
        { data, info ->
            val sample = copySample(Track.AUDIO, data, info)
            forEachSink { it.write(sample) }
        },
    )

    // Penulis yang gagal tidak boleh membuat pasangannya kehilangan sample
    private fun forEachSink(write: (SampleSink<MediaFormat>) -> Unit) = sinks.forEach {
        try { write(it) } catch (e: Throwable) { onFailure(e) }
    }

    fun stop() {
        isRunning = false
        // Sebelum join, supaya read yang sedang menunggu kembali. Melempar kalau belum sempat mulai
        runCatching { record.stop() }
        drainThread?.join()
        record.unregisterAudioRecordingCallback(silenceWatcher)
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
