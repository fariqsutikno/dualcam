package com.fariq.dualcam.record

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import com.fariq.dualcam.storage.VideoFile
import java.nio.ByteBuffer

enum class Track { VIDEO, AUDIO }

/** Menulis video + audio ke satu MP4. Dipanggil dari beberapa thread. */
class Mp4Writer(private val file: VideoFile) {
    private class Sample(val track: Track, val data: ByteBuffer, val info: MediaCodec.BufferInfo)

    private val muxer = MediaMuxer(file.descriptor.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val indexes = mutableMapOf<Track, Int>()
    private val pending = mutableListOf<Sample>()
    private var started = false
    private var videoSamples = 0

    @Synchronized
    fun addTrack(track: Track, format: MediaFormat) {
        indexes[track] = muxer.addTrack(format)
        if (indexes.size == Track.entries.size) {
            muxer.start()
            started = true
            pending.forEach { write(it.track, it.data, it.info) }
            pending.clear()
        }
    }

    @Synchronized
    fun write(track: Track, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (!started) {
            // Simpan dulu supaya keyframe pertama tidak hilang
            val copy = ByteBuffer.allocate(info.size)
            data.position(info.offset).limit(info.offset + info.size)
            copy.put(data).flip()
            val copyInfo = MediaCodec.BufferInfo()
            copyInfo.set(0, info.size, info.presentationTimeUs, info.flags)
            pending += Sample(track, copy, copyInfo)
            return
        }
        muxer.writeSampleData(indexes.getValue(track), data, info)
        if (track == Track.VIDEO) videoSamples++
    }

    @Synchronized
    fun close(): Boolean {
        var success = started && videoSamples > 0
        try {
            if (started) muxer.stop()
        } catch (e: IllegalStateException) {
            success = false
        }
        muxer.release()
        file.finish(success)
        return success
    }
}
