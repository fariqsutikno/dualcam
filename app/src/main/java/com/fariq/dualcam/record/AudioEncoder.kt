package com.fariq.dualcam.record

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import com.fariq.dualcam.Config
import kotlin.concurrent.thread

/** Satu mikrofon, hasil AAC-nya ditulis ke semua file. */
@SuppressLint("MissingPermission") // izin sudah dicek di MainActivity
class AudioEncoder(private val writers: List<Mp4Writer>) {
    private val bufferSize = maxOf(
        AudioRecord.getMinBufferSize(
            Config.AUDIO_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        ),
        8192,
    )
    private val record = AudioRecord(
        MediaRecorder.AudioSource.CAMCORDER, Config.AUDIO_SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize * 2,
    )
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, Config.AUDIO_SAMPLE_RATE, 1)
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        format.setInteger(MediaFormat.KEY_BIT_RATE, Config.AUDIO_BITRATE)
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, bufferSize)
        configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    }
    private var worker: Thread? = null
    @Volatile private var running = false
    private var lastPtsUs = 0L

    fun start() {
        codec.start()
        record.startRecording()
        running = true
        worker = thread(name = "audio") {
            val pcm = ByteArray(4096)
            while (running) {
                val read = record.read(pcm, 0, pcm.size)
                if (read > 0) feed(pcm, read, 0)
                output(0)
            }
            feed(pcm, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            var tries = 0
            while (!output(10_000) && tries++ < 100) Unit
        }
    }

    private fun feed(pcm: ByteArray, length: Int, flags: Int) {
        val index = codec.dequeueInputBuffer(10_000)
        if (index < 0) return
        codec.getInputBuffer(index)?.apply { clear(); put(pcm, 0, length) }
        val durationUs = length / 2 * 1_000_000L / Config.AUDIO_SAMPLE_RATE
        lastPtsUs = maxOf(lastPtsUs + 1, System.nanoTime() / 1000 - durationUs)
        codec.queueInputBuffer(index, 0, length, lastPtsUs, flags)
    }

    private fun output(timeoutUs: Long): Boolean = codec.drain(
        timeoutUs,
        { format -> writers.forEach { it.addTrack(Track.AUDIO, format) } },
        { data, info -> writers.forEach { it.write(Track.AUDIO, data, info) } },
    )

    fun stop() {
        if (worker != null) {
            running = false
            worker?.join()
            record.stop()
            codec.stop()
        }
        record.release()
        codec.release()
    }
}
