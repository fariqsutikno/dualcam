package com.fariq.dualcam.record

import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Mp4Muxer
import androidx.media3.muxer.SeekableMuxerOutput
import com.fariq.dualcam.storage.VideoFile
import java.io.FileOutputStream
import java.io.IOException

enum class Track { VIDEO, AUDIO }

// Sekitar 2 detik video + audio. Yang masih antre ikut hilang kalau aplikasi mati, ditambah satu
// batch muxer (sekitar 1 detik)
private const val MAX_QUEUED_SAMPLES = 150

/**
 * Menulis video + audio ke satu MP4 yang tetap terbaca kalau aplikasi mati di tengah rekaman.
 * Dipanggil dari beberapa thread; muxer hanya disentuh di thread [queue].
 */
@OptIn(UnstableApi::class)
class Mp4Writer(private val file: VideoFile) : SampleSink<MediaFormat> {
    private val queue = WriteQueue(MAX_QUEUED_SAMPLES)
    // Batching mengecilkan indeks; muxer tidak perlu menyalin karena tiap sample sudah salinan
    private val muxer = Mp4Muxer.Builder(
        SeekableMuxerOutput.of(FileOutputStream(file.descriptor.fileDescriptor)),
    ).setSampleBatchingEnabled(true).setSampleCopyingEnabled(false).build()
    private val trackIds = mutableMapOf<Track, Int>()
    private val heldSamples = mutableListOf<EncodedSample>()
    private var startTimeUs: Long? = null
    private var videoSamples = 0
    // Tanpa lock: ditandai juga dari thread render, yang tidak boleh menunggu penulisan
    @Volatile private var isBroken = false

    override fun markBroken() {
        isBroken = true
    }

    override fun addTrack(track: Track, format: MediaFormat) = queue.post {
        markingBroken { trackIds[track] = muxer.addTrack(MediaFormatUtil.createFormatFromMediaFormat(format)) }
    }

    // Satu antrean untuk berapa pun sample, supaya menyerahkan isi penampung tidak menahan pemanggil
    override fun write(samples: List<EncodedSample>) = queue.post { markingBroken { samples.forEach(::holdOrWrite) } }

    private inline fun markingBroken(writeToFile: () -> Unit) {
        try {
            writeToFile()
        } catch (e: Throwable) {
            markBroken()
            // IOException dari muxer berarti file tidak bisa ditulis, misalnya memori penuh
            throw if (generateSequence(e) { it.cause }.any { it is IOException }) StorageWriteFailure(e) else e
        }
    }

    private fun holdOrWrite(sample: EncodedSample) {
        if (startTimeUs != null) return writeFromStart(sample)

        // Simpan dulu supaya keyframe pertama tidak hilang
        heldSamples += sample
        // Tunggu sample dari kedua track supaya waktu awalnya sama dan suara tetap sinkron
        if (Track.entries.all { wanted -> heldSamples.any { it.track == wanted } }) writeHeldSamples()
    }

    private fun writeHeldSamples() {
        startTimeUs = heldSamples.minOfOrNull { it.timeUs } ?: return
        heldSamples.forEach(::writeFromStart)
        heldSamples.clear()
    }

    private fun writeFromStart(sample: EncodedSample) {
        val timeUs = (sample.timeUs - checkNotNull(startTimeUs)).coerceAtLeast(0)
        val flags = if (sample.isKeyFrame) C.BUFFER_FLAG_KEY_FRAME else 0
        // Salinan posisi: sample suara yang sama dipakai dua penulis
        val data = sample.data.duplicate()
        muxer.writeSampleData(trackIds.getValue(sample.track), data, BufferInfo(timeUs, data.remaining(), flags))
        if (sample.track == Track.VIDEO) videoSamples++
    }

    fun close(): SaveOutcome = queue.closeWith {
        // Salah satu track mungkin tidak pernah mengirim sample; yang tertahan tetap ditulis
        val isFlushed = runCatching {
            if (startTimeUs == null && Track.VIDEO in trackIds) writeHeldSamples()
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
