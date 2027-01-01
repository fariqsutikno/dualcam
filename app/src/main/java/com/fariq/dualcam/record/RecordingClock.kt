package com.fariq.dualcam.record

private const val STILL_PAUSED_NS = Long.MAX_VALUE

/** Bagian waktu nyata [fromNs, untilNs) yang direkam, mulai di [recordingNs] menurut rekaman. */
class KeptSpan(val fromNs: Long, val untilNs: Long, val recordingNs: Long)

/**
 * Waktu satu rekaman, dipakai gambar dan suara: waktu nyata (basis System.nanoTime()) dikurangi
 * semua jeda. Sample dinilai menurut waktu tangkapnya, bukan kapan ia sampai, jadi keduanya
 * terpotong di saat yang sama. Thread-safe.
 */
class RecordingClock {
    private class Pause(val startNs: Long, var endNs: Long = STILL_PAUSED_NS)

    private val pauses = mutableListOf<Pause>()
    private var latestSampleNs = 0L

    @get:Synchronized
    val isPaused: Boolean get() = pauses.lastOrNull()?.endNs == STILL_PAUSED_NS

    @Synchronized
    fun pause(nowNs: Long) {
        if (!isPaused) pauses += Pause(boundaryNs(nowNs))
    }

    @Synchronized
    fun resume(nowNs: Long) {
        if (isPaused) pauses.last().endNs = boundaryNs(nowNs)
    }

    // Jam frame bisa sedikit di depan System.nanoTime(). Batas tidak boleh mendahului sample yang
    // sudah diputuskan, kalau tidak waktu rekaman bisa mundur dan muxer menolaknya
    private fun boundaryNs(nowNs: Long) = maxOf(nowNs, latestSampleNs + 1)

    /** @return null kalau [capturedNs] jatuh di dalam jeda. */
    fun recordingTimeNs(capturedNs: Long): Long? = keptSpans(capturedNs, capturedNs + 1).firstOrNull()?.recordingNs

    @Synchronized
    fun keptSpans(startNs: Long, endNs: Long): List<KeptSpan> {
        latestSampleNs = maxOf(latestSampleNs, endNs - 1)
        val spans = mutableListOf<KeptSpan>()
        var fromNs = startNs
        var skippedNs = 0L
        for (pause in pauses) {
            if (pause.startNs >= endNs) break
            if (fromNs < pause.startNs) spans += KeptSpan(fromNs, pause.startNs, fromNs - skippedNs)
            if (pause.endNs == STILL_PAUSED_NS) return spans
            fromNs = maxOf(fromNs, pause.endNs)
            skippedNs += pause.endNs - pause.startNs
        }
        if (fromNs < endNs) spans += KeptSpan(fromNs, endNs, fromNs - skippedNs)
        return spans
    }

    /** Total lama jeda sampai [nowNs]. */
    @Synchronized
    fun pausedNs(nowNs: Long): Long = pauses.sumOf { (minOf(it.endNs, nowNs) - it.startNs).coerceAtLeast(0) }
}
