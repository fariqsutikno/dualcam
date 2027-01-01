package com.fariq.dualcam.record

import java.nio.ByteBuffer

/** Satu sample hasil encode. [data] milik sample ini; pembaca memakai duplicate(). */
class EncodedSample(val track: Track, val data: ByteBuffer, val timeUs: Long, val isKeyFrame: Boolean)

/** Tujuan hasil encode satu file. [F] format track-nya. */
interface SampleSink<F> {
    fun addTrack(track: Track, format: F)
    fun write(samples: List<EncodedSample>)
    fun write(sample: EncodedSample) = write(listOf(sample))

    /** Versi ini gagal di suatu tempat, jadi filenya tidak utuh. */
    fun markBroken()
}

/**
 * Menampung [holdUs] terakhir satu file di memori sampai filenya dibuat, lalu meneruskan semuanya.
 * Isinya selalu mulai dari keyframe video. Rekaman biasa memasang file sebelum ada sample, jadi
 * hanya meneruskan. Thread-safe.
 */
class SampleHold<F>(private val holdUs: Long, private val maxBytes: Int) : SampleSink<F> {
    private val formats = mutableMapOf<Track, F>()
    private val video = ArrayDeque<EncodedSample>()
    private val audio = ArrayDeque<EncodedSample>()
    private var heldBytes = 0
    private var newestUs = 0L
    private var isBroken = false
    private var file: SampleSink<F>? = null
    // Suara yang lebih tua dari keyframe pertama di file tidak boleh menyusul
    private var fileStartUs = Long.MIN_VALUE
    private var isAwaitingKeyFrame = false

    @Synchronized
    override fun addTrack(track: Track, format: F) {
        formats[track] = format
        file?.addTrack(track, format)
    }

    override fun markBroken() {
        synchronized(this) {
            isBroken = true
            file
        }?.markBroken()
    }

    override fun write(samples: List<EncodedSample>) {
        for (sample in samples) {
            // Ditulis di luar lock: file boleh menahan, sedangkan thread encoder lain tidak
            val target = synchronized(this) {
                if (file == null) keep(sample)
                file?.takeIf { belongsInFile(sample) }
            }
            target?.write(sample)
        }
    }

    /**
     * Sekali saja. Yang tertampung diserahkan dalam satu panggilan di dalam lock, supaya sample baru
     * pasti antre di belakangnya.
     */
    @Synchronized
    fun attach(sink: SampleSink<F>) {
        formats.forEach { (track, format) -> sink.addTrack(track, format) }
        if (isBroken) sink.markBroken()
        val keyFrame = video.firstOrNull()
        if (keyFrame != null) {
            fileStartUs = keyFrame.timeUs
            // Urut waktu, karena file menentukan waktu awalnya dari sample pertama tiap track
            sink.write((video + audio).sortedBy { it.timeUs })
        } else {
            // Belum ada video: file baru mulai di keyframe berikutnya, suara lama tidak ikut
            isAwaitingKeyFrame = newestUs > 0
        }
        video.clear()
        audio.clear()
        heldBytes = 0
        file = sink
    }

    private fun belongsInFile(sample: EncodedSample): Boolean {
        if (sample.track == Track.AUDIO) return sample.timeUs >= fileStartUs
        if (sample.isKeyFrame) isAwaitingKeyFrame = false
        return !isAwaitingKeyFrame
    }

    private fun keep(sample: EncodedSample) {
        // Frame tanpa keyframe di depannya tidak bisa diputar
        if (sample.track == Track.VIDEO && video.isEmpty() && !sample.isKeyFrame) return
        (if (sample.track == Track.VIDEO) video else audio).addLast(sample)
        heldBytes += sample.data.remaining()
        newestUs = maxOf(newestUs, sample.timeUs)
        trim()
    }

    private fun trim() {
        while (video.isNotEmpty() && (newestUs - video.first().timeUs > holdUs || heldBytes > maxBytes)) {
            // Satu kelompok sekaligus: keyframe beserta frame yang bergantung padanya
            do drop(video) while (video.isNotEmpty() && !video.first().isKeyFrame)
        }
        val oldestAllowedUs = video.firstOrNull()?.timeUs ?: (newestUs - holdUs)
        while (audio.isNotEmpty() && (audio.first().timeUs < oldestAllowedUs || heldBytes > maxBytes)) drop(audio)
    }

    private fun drop(samples: ArrayDeque<EncodedSample>) {
        heldBytes -= samples.removeFirst().data.remaining()
    }
}
