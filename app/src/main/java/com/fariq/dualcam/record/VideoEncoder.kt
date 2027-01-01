package com.fariq.dualcam.record

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.view.Surface
import com.fariq.dualcam.Config
import kotlin.concurrent.thread

/** Encoder H.264 yang menerima gambar lewat Surface. */
class VideoEncoder(width: Int, height: Int, bitrate: Int, private val writer: Mp4Writer) {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    val surface: Surface
    private var drainThread: Thread? = null
    @Volatile private var stopping = false

    init {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, Config.FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        surface = codec.createInputSurface()
    }

    fun start() {
        codec.start()
        drainThread = thread(name = "video-drain") {
            var idleAfterStop = 0
            var done = false
            while (!done && idleAfterStop < 100) {
                done = codec.drain(
                    10_000,
                    { writer.addTrack(Track.VIDEO, it) },
                    { data, info -> writer.write(Track.VIDEO, data, info) },
                )
                if (stopping) idleAfterStop++
            }
        }
    }

    fun stop() {
        if (drainThread != null) {
            stopping = true
            codec.signalEndOfInputStream()
            drainThread?.join()
            codec.stop()
        }
        codec.release()
        surface.release()
    }
}
