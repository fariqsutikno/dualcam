package com.fariq.dualcam.record

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingClockTest {
    private val clock = RecordingClock()

    @Test
    fun `tanpa jeda waktu rekaman sama dengan waktu nyata`() =
        assertEquals(500L, clock.recordingTimeNs(500))

    @Test
    fun `sample sebelum, di dalam, dan sesudah jeda`() {
        clock.pause(1_000)
        clock.resume(3_000)

        assertEquals(999L, clock.recordingTimeNs(999))
        assertNull(clock.recordingTimeNs(1_000))
        assertNull(clock.recordingTimeNs(2_999))
        assertEquals(1_000L, clock.recordingTimeNs(3_000))
    }

    @Test
    fun `selama masih jeda semua sample sesudahnya dibuang`() {
        clock.pause(1_000)

        assertTrue(clock.isPaused)
        assertNull(clock.recordingTimeNs(1_000_000))
        assertEquals(900L, clock.recordingTimeNs(900))
    }

    @Test
    fun `beberapa jeda dikurangkan semuanya`() {
        clock.pause(100)
        clock.resume(200)
        clock.pause(300)
        clock.resume(600)

        assertEquals(50L, clock.recordingTimeNs(50))
        assertEquals(150L, clock.recordingTimeNs(250))
        assertEquals(250L, clock.recordingTimeNs(650))
        assertEquals(400L, clock.pausedNs(nowNs = 700))
    }

    @Test
    fun `jeda dua kali tetap satu jeda`() {
        clock.pause(100)
        clock.pause(200)
        clock.resume(300)

        assertFalse(clock.isPaused)
        assertEquals(200L, clock.pausedNs(nowNs = 400))
    }

    @Test
    fun `lanjut tanpa jeda tidak mengubah apa pun`() {
        clock.resume(100)

        assertEquals(200L, clock.recordingTimeNs(200))
        assertEquals(0L, clock.pausedNs(nowNs = 300))
    }

    @Test
    fun `lama jeda yang masih berjalan ikut dihitung`() {
        clock.pause(100)

        assertEquals(400L, clock.pausedNs(nowNs = 500))
    }

    @Test
    fun `potongan yang melewati jeda dipotong di kedua batas`() {
        clock.pause(100)
        clock.resume(200)

        val spans = clock.keptSpans(startNs = 50, endNs = 250)

        assertEquals(listOf(50L to 100L, 200L to 250L), spans.map { it.fromNs to it.untilNs })
        assertEquals(listOf(50L, 100L), spans.map { it.recordingNs })
    }

    // Jam frame bisa sedikit di depan System.nanoTime(); yang sudah ditulis tidak boleh disusul mundur
    @Test
    fun `batas jeda tidak mendahului sample yang sudah direkam`() {
        assertEquals(1_060L, clock.recordingTimeNs(1_060))
        clock.pause(1_000)
        clock.resume(1_010)

        assertTrue(checkNotNull(clock.recordingTimeNs(1_094)) > 1_060)
    }

    @Test
    fun `lanjut tidak menghidupkan lagi waktu yang sudah dibuang`() {
        clock.pause(1_000)
        assertNull(clock.recordingTimeNs(2_060))
        clock.resume(2_000)

        assertNull(clock.recordingTimeNs(2_060))
        assertEquals(1_000L, clock.recordingTimeNs(2_061))
    }
}
