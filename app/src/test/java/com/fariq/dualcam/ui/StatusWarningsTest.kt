package com.fariq.dualcam.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class StatusWarningsTest {
    @Test
    fun `memori diperingatkan mulai di bawah 30 menit`() {
        assertEquals(null, lowStorageMinutes(30 * 60))
        assertEquals(29L, lowStorageMinutes(30 * 60 - 1))
        assertEquals(25L, lowStorageMinutes(25 * 60 + 59))
        assertEquals(0L, lowStorageMinutes(0))
    }

    @Test
    fun `baterai diperingatkan di 15 persen ke bawah selama tidak dicas`() {
        assertEquals(true, isBatteryLow(15, isPluggedIn = false))
        assertEquals(false, isBatteryLow(16, isPluggedIn = false))
        assertEquals(false, isBatteryLow(5, isPluggedIn = true))
    }
}
