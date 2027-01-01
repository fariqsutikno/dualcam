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
import java.io.IOException
import java.nio.ByteBuffer

enum class Track { VIDEO, AUDIO }

// Sekitar 2 detik video + audio. Yang masih antre ikut hilang kalau aplikasi mati, ditambah satu
// batch muxer (sekitar 1 detik)
private const val MAX_QUEUED_SAMPLES = 150

/**
 * Menulis video + audio ke satu MP4 yang tetap terbaca kalau aplikasi mati di tengah rekaman.
 * Dipanggil dari beberapa thread; muxer hanya disentuh di thread [queue].
 */
@OptIn(UnstableApi::class)
class Mp4Writer(private val file: VideoFile) {
    private class Sample(val track: Track, val data: ByteBuffer, val info: BufferInfo)

    private val queue = WriteQueue(MAX_QUEUED_SAMPLES)
    // Batching mengecilkan indeks; muxer tidak perlu menyalin karena write() sudah menyalin
    private val muxer = Mp4Muxer.Builder(
        SeekableMuxerOutput.of(FileOutputStream(file.descriptor.fileDescriptor)),
    ).setSampleBatchingEnabled(true).setSampleCopyingEnabled(false).build()
    private val trackIds = mutableMapOf<Track, Int>()
    private val heldSamples = mutableListOf<Sample>()
    private var startTimeUs: Long? = null
    private var videoSamples = 0
    // Tanpa lock: ditandai juga dari thread render, yang tidak boleh menunggu penulisan
    @Volatile private var isBroken = false

    /** Versi ini gagal di suatu tempat, jadi filenya tidak utuh. */
    fun markBroken() {
        isBroken = true
    }

    fun addTrack(track: Track, format: MediaFormat) = queue.post {
        markingBroken { trackIds[track] = muxer.addTrack(MediaFormatUtil.createFormatFromMediaFormat(format)) }
    }

    /** Menyalin [data] lalu langsung kembali, supaya buffer codec bisa segera dilepas. */
    fun write(track: Track, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (info.size == 0) return
        // Salinan posisi: satu buffer audio dipakai dua penulis
        val source = data.duplicate()
        source.limit(info.offset + info.size).position(info.offset)
        val copy = ByteBuffer.allocate(info.size).put(source)
        copy.flip()
        val sample = Sample(track, copy, MuxerUtil.getMuxerBufferInfoFromMediaCodecBufferInfo(info))
        queue.post { markingBroken { holdOrWrite(sample) } }
    }

    private inline fun markingBroken(writeToFile: () -> Unit) {
        try {
            writeToFile()
        } catch (e: Throwable) {
            markBroken()
            // IOException dari muxer berarti file tidak bisa ditulis, misalnya memori penuh
            throw if (generateSequence(e) { it.cause }.any { it is IOException }) StorageWriteFailure(e) else e
        }
    }

    private fun holdOrWrite(sample: Sample) {
        if (startTimeUs != null) return writeFromStart(sample.track, sample.data, sample.info)

        // Simpan dulu supaya keyframe pertama tidak hilang
        heldSamples += sample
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

    fun close(): SaveOutcome = queue.closeWith {
        // Salah satu track mungkin tidak pernah mengirim sample; yang tertahan tetap ditulis
        val isFlushed = runCatching {
            if (startTimeUs == null && trackIds.size == Track.entries.size) writeHeldSamples()
        }.isSuccess
        val isClosed = runCatching { muxer.close() }.isSuccess
        val isFinalized = isFlushed && isClosed
        when {
            !file.finish(hasVideo = videoSamples > 0, isFinalized) -> SaveOutcome.FAILED
            isBroken || !isFinalized -> SaveOutcome.CUT_SHORT
            else -> SaveOutcome.COMPLETE
        }
    }
}
