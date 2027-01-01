package com.fariq.dualcam.record

import com.fariq.dualcam.Config

private const val BYTES_PER_SAMPLE = 2
private const val NS_PER_SECOND = 1_000_000_000L
private const val NS_PER_US = 1_000L
// Makin besar makin halus, tetapi makin lambat mengikuti jam sistem (sekitar 3 detik untuk 64)
private const val CHUNKS_TO_FOLLOW_SYSTEM_CLOCK = 64

/** Bagian satu potongan PCM yang direkam, beserta waktunya menurut rekaman. */
class PcmSlice(val fromByte: Int, val byteCount: Int, val ptsUs: Long, val durationUs: Long)

/** Memotong aliran PCM mono 16-bit di batas jeda, per sample. Hanya untuk thread audio. */
class PcmSlicer(private val clock: RecordingClock) {
    private var expectedStartNs: Long? = null

    /** @param arrivedNs System.nanoTime() saat potongan selesai dibaca. */
    fun slice(byteCount: Int, arrivedNs: Long): List<PcmSlice> {
        val durationNs = byteCount / BYTES_PER_SAMPLE * NS_PER_SECOND / Config.AUDIO_SAMPLE_RATE
        val startNs = captureStartNs(arrivedNs - durationNs)
        expectedStartNs = startNs + durationNs
        return clock.keptSpans(startNs, startNs + durationNs).mapNotNull { span ->
            val fromByte = byteOffset(span.fromNs - startNs)
            val untilByte = byteOffset(span.untilNs - startNs)
            if (untilByte <= fromByte) return@mapNotNull null
            PcmSlice(
                fromByte, untilByte - fromByte,
                ptsUs = span.recordingNs / NS_PER_US,
                durationUs = (span.untilNs - span.fromNs) / NS_PER_US,
            )
        }
    }

    // Potongan itu bersambungan, sedangkan waktu datangnya tidak teratur (thread terlambat membaca).
    // Jadi waktu tangkap mengikuti jumlah sample, dan hanya pelan-pelan ditarik ke jam sistem
    private fun captureStartNs(observedNs: Long): Long {
        val expectedNs = expectedStartNs ?: return observedNs
        return expectedNs + (observedNs - expectedNs) / CHUNKS_TO_FOLLOW_SYSTEM_CLOCK
    }

    // Dibulatkan: durationNs sudah terpangkas, dan memangkas lagi membuang satu sample tiap potongan
    private fun byteOffset(offsetNs: Long) =
        ((offsetNs * Config.AUDIO_SAMPLE_RATE + NS_PER_SECOND / 2) / NS_PER_SECOND).toInt() * BYTES_PER_SAMPLE
}
