package com.fariq.dualcam.record

import com.fariq.dualcam.Config
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val CHUNK_BYTES = 4096
private const val CHUNK_NS = CHUNK_BYTES / 2 * 1_000_000_000L / Config.AUDIO_SAMPLE_RATE
private const val FRAME_NS = 33_333_333L
private const val MS = 1_000_000L

class PcmSlicerTest {
    private val clock = RecordingClock()
    private val slicer = PcmSlicer(clock)

    // Potongan ke-n selesai ditangkap pada (n + 1) * CHUNK_NS
    private fun chunk(index: Int, lateNs: Long = 0) =
        slicer.slice(CHUNK_BYTES, arrivedNs = (index + 1) * CHUNK_NS + lateNs)

    @Test
    fun `tanpa jeda semua sample diteruskan`() {
        repeat(1_000) {
            val slices = chunk(it)
            assertEquals(CHUNK_BYTES, slices.single().byteCount)
        }
    }

    @Test
    fun `potongan di batas jeda dipotong per sample`() {
        chunk(0)
        clock.pause(CHUNK_NS + CHUNK_NS / 2)

        val slice = chunk(1).single()

        assertEquals(0, slice.fromByte)
        assertEquals(CHUNK_BYTES / 2, slice.byteCount)
    }

    @Test
    fun `potongan yang ditangkap sebelum jeda tetap direkam walau datang sesudahnya`() {
        chunk(0)
        // Keterlambatan 100 ms hanya boleh menggeser perkiraan waktu tangkap sedikit
        clock.pause(2 * CHUNK_NS + 5 * MS)

        assertEquals(CHUNK_BYTES, chunk(1, lateNs = 100 * MS).sumOf { it.byteCount })
    }

    @Test
    fun `potongan di dalam jeda dibuang dan sesudahnya menyambung`() {
        val first = chunk(0).single()
        clock.pause(CHUNK_NS)
        assertTrue(chunk(1).isEmpty())
        clock.resume(5 * CHUNK_NS)
        repeat(3) { assertTrue(chunk(2 + it).isEmpty()) }

        val next = chunk(5).single()

        assertTrue(next.ptsUs - (first.ptsUs + CHUNK_NS / 1_000) in -1L..1L)
    }

    @Test
    fun `dua puluh jeda tidak menggeser suara dari gambar`() {
        var audioBytes = 0L
        var lastAudioPtsUs = -1L
        var lastVideoNs = 0L
        var chunkIndex = 0
        var frameIndex = 1
        var nowNs = 0L

        fun runUntil(endNs: Long) {
            while ((chunkIndex + 1) * CHUNK_NS <= endNs) {
                // Kedatangan tidak teratur, sampai 15 ms
                for (slice in chunk(chunkIndex, lateNs = (chunkIndex % 4) * 5 * MS)) {
                    assertTrue(slice.ptsUs > lastAudioPtsUs)
                    lastAudioPtsUs = slice.ptsUs
                    audioBytes += slice.byteCount
                }
                chunkIndex++
            }
            while (frameIndex * FRAME_NS <= endNs) {
                clock.recordingTimeNs(frameIndex * FRAME_NS)?.let {
                    assertTrue(it > lastVideoNs)
                    lastVideoNs = it
                }
                frameIndex++
            }
            nowNs = endNs
        }

        repeat(20) {
            runUntil(nowNs + 1_234 * MS)
            clock.pause(nowNs)
            runUntil(nowNs + 777 * MS)
            clock.resume(nowNs)
        }
        runUntil(nowNs + 2_000 * MS)

        val audioNs = audioBytes / 2 * 1_000_000_000L / Config.AUDIO_SAMPLE_RATE
        assertTrue("selisih ${(audioNs - lastVideoNs) / MS} ms", Math.abs(audioNs - lastVideoNs) < 50 * MS)
        assertTrue(Math.abs(lastAudioPtsUs * 1_000 - lastVideoNs) < 100 * MS)
    }
}
