package com.fariq.dualcam.record

import android.media.MediaCodec
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Mp4Muxer
import androidx.media3.muxer.MuxerUtil
import androidx.media3.muxer.SeekableMuxerOutput
import com.fariq.dualcam.storage.VideoFile
import java.io.FileOutputStream
import java.nio.ByteBuffer

enum class Track { VIDEO, AUDIO }

/**
 * Menulis video + audio ke satu MP4 yang tetap terbaca kalau aplikasi mati di tengah rekaman.
 * Dipanggil dari beberapa thread.
 */
@OptIn(UnstableApi::class)
class Mp4Writer(private val file: VideoFile) {
    private class Sample(val track: Track, val data: ByteBuffer, val info: BufferInfo)

    // Batching mengecilkan indeks; copy perlu karena buffer MediaCodec dipakai ulang
    private val muxer = Mp4Muxer.Builder(
        SeekableMuxerOutput.of(FileOutputStream(file.descriptor.fileDescriptor)),
    ).setSampleBatchingEnabled(true).setSampleCopyingEnabled(true).build()
    private val trackIds = mutableMapOf<Track, Int>()
    private val heldSamples = mutableListOf<Sample>()
    private var startTimeUs: Long? = null
    private var videoSamples = 0

    @Synchronized
    fun addTrack(track: Track, format: MediaFormat) {
        trackIds[track] = muxer.addTrack(MediaFormatUtil.createFormatFromMediaFormat(format))
    }

    @Synchronized
    fun write(track: Track, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (info.size == 0) return
        // Salinan posisi: satu buffer audio dipakai dua penulis
        val sample = data.duplicate()
        sample.limit(info.offset + info.size).position(info.offset)
        val muxerInfo = MuxerUtil.getMuxerBufferInfoFromMediaCodecBufferInfo(info)
        if (startTimeUs != null) return writeFromStart(track, sample, muxerInfo)

        // Simpan dulu supaya keyframe pertama tidak hilang
        val copy = ByteBuffer.allocate(info.size).put(sample)
        copy.flip()
        heldSamples += Sample(track, copy, muxerInfo)
        // Tunggu sample dari kedua track supaya waktu awalnya sama dan suara tetap sinkron
        if (Track.entries.all { wanted -> heldSamples.any { it.track == wanted } }) writeHeldSamples()
    }

    private fun writeHeldSamples() {
        startTimeUs = heldSamples.minOfOrNull { it.info.presentationTimeUs } ?: return
        heldSamples.forEach { writeFromStart(it.track, it.data, it.info) }
        heldSamples.clear()
    }

    private fun writeFromStart(track: Track, data: ByteBuffer, info: BufferInfo) {
        val timeUs = (info.presentationTimeUs - checkNotNull(startTimeUs)).coerceAtLeast(0)
        muxer.writeSampleData(trackIds.getValue(track), data, BufferInfo(timeUs, info.size, info.flags))
        if (track == Track.VIDEO) videoSamples++
    }

    /** @return true kalau video tersimpan. */
    @Synchronized
    fun close(): Boolean {
        // Salah satu track mungkin tidak pernah mengirim sample; yang tertahan tetap ditulis
        val isFlushed = runCatching {
            if (startTimeUs == null && trackIds.size == Track.entries.size) writeHeldSamples()
        }.isSuccess
        val isClosed = runCatching { muxer.close() }.isSuccess
        return file.finish(hasVideo = videoSamples > 0, isFinalized = isFlushed && isClosed)
    }
}
