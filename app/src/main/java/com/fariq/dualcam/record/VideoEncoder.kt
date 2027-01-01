package com.fariq.dualcam.record

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.view.Surface
import com.fariq.dualcam.Config
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.videoSize
import kotlin.concurrent.thread

/** Dari [choices], fps yang sanggup dipakai kedua video di semua cara HP dipegang. */
fun encodableFps(source: PixelSize, choices: List<Int>): List<Int> {
    // Urutan yang sama dengan pilihan createEncoderByType
    val video = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .firstOrNull { it.isEncoder && MediaFormat.MIMETYPE_VIDEO_AVC in it.supportedTypes }
        ?.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)?.videoCapabilities
    fun canEncode(size: PixelSize, fps: Int) =
        video?.areSizeAndRateSupported(size.width, size.height, fps.toDouble()) == true
    return choices.filter { fps ->
        // Bawaan tetap jalan seperti sebelum ada pilihan, apa pun kata laporan encoder
        fps == Config.DEFAULT_FPS || HoldOrientation.entries.all { hold ->
            listOf(false, true).all { isPortrait ->
                val wanted = videoSize(source, isPortrait, hold, fps)
                canEncode(wanted.pixels, fps) || wanted.fallback?.let { canEncode(it.pixels, fps) } == true
            }
        }
    }
}

/** Encoder H.264 yang menerima gambar lewat Surface. */
class VideoEncoder(
    val size: PixelSize,
    bitrate: Int,
    fps: Int,
    private val sink: SampleSink<MediaFormat>,
    private val onFailure: (Throwable) -> Unit,
) {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    val surface: Surface
    private var drainThread: Thread? = null
    @Volatile private var isStopping = false

    init {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, size.width, size.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = codec.createInputSurface()
        } catch (e: Exception) {
            codec.release()
            throw e
        }
    }

    fun start() {
        codec.start()
        drainThread = thread(name = "video-drain") {
            var drainsAfterStop = 0
            var isDone = false
            while (!isDone && drainsAfterStop < MAX_DRAINS_AFTER_STOP) {
                try {
                    isDone = codec.drain(
                        DRAIN_TIMEOUT_US,
                        { format -> reportingFailure { sink.addTrack(Track.VIDEO, format) } },
                        { data, info -> reportingFailure { sink.write(copySample(Track.VIDEO, data, info)) } },
                    )
                } catch (e: Exception) {
                    // Codec-nya sendiri rusak; tidak ada lagi yang bisa dikuras
                    sink.markBroken()
                    onFailure(e)
                    break
                }
                if (isStopping) drainsAfterStop++
            }
        }
    }

    // Gagal menulis tidak boleh menghentikan pengurasan, supaya encoder tidak macet
    private fun reportingFailure(write: () -> Unit) {
        try { write() } catch (e: Throwable) { onFailure(e) }
    }

    /** Jangan dipanggil dari thread penguras. */
    fun stop() {
        drainThread?.let {
            isStopping = true
            // Codec yang sudah gagal melempar di sini; threadnya tetap harus ditunggu
            runCatching { codec.signalEndOfInputStream() }
            it.join()
            runCatching { codec.stop() }
        }
        codec.release()
        surface.release()
    }

    private companion object {
        const val DRAIN_TIMEOUT_US = 10_000L
        // Terhitung juga jeda antarframe di encoder lambat; batas yang pendek memotong ekor video
        const val MAX_DRAINS_AFTER_STOP = 1_000
    }
}
