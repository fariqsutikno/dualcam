package com.fariq.dualcam.gl

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameClockTest {
    private val clock = FrameClock()

    @Test
    fun `jarak antarframe mengikuti waktu kamera, basisnya jam sistem`() {
        assertEquals(10_000_000L, clock.timeNs(capturedNs = 5_000_000, nowNs = 10_000_000))
        assertEquals(43_000_000L, clock.timeNs(capturedNs = 38_000_000, nowNs = 90_000_000))
    }

    @Test
    fun `tanpa waktu kamera memakai jam sistem`() =
        assertEquals(7_000_000L, clock.timeNs(capturedNs = 0, nowNs = 7_000_000))

    @Test
    fun `waktu selalu maju`() {
        val first = clock.timeNs(capturedNs = 5_000_000, nowNs = 10_000_000)
        assertEquals(first + 1_000, clock.timeNs(capturedNs = 5_000_000, nowNs = 20_000_000))
    }
}
