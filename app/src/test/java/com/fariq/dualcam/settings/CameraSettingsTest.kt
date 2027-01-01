package com.fariq.dualcam.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraSettingsTest {
    @Test fun `timer tersimpan dibaca kembali`() {
        assertEquals(TimerChoice.TEN, parseTimerChoice(10))
    }

    @Test fun `timer yang tidak dikenal kembali ke mati`() {
        for (stored in listOf(null, 5, "3", true)) assertEquals(TimerChoice.OFF, parseTimerChoice(stored))
    }

    @Test fun `grid yang tidak dikenal kembali ke mati`() {
        assertEquals(true, parseGridOn(true))
        for (stored in listOf(null, 1, "true")) assertEquals(false, parseGridOn(stored))
    }

    @Test
    fun `rekam mundur awalnya mati`() {
        assertEquals(true, parsePreRollOn(true))
        for (stored in listOf(null, 1, "true")) assertEquals(false, parsePreRollOn(stored))
    }

    @Test
    fun `fps yang tidak dikenal kembali ke 30`() {
        assertEquals(60, parseFps(60))
        for (stored in listOf(null, 15, "60", true)) assertEquals(30, parseFps(stored))
    }

    @Test
    fun `tanggal awalnya mati`() {
        assertEquals(true, parseTimestampOn(true))
        for (stored in listOf(null, 1, "true")) assertEquals(false, parseTimestampOn(stored))
    }

    @Test
    fun `hemat awalnya mati`() {
        assertEquals(true, parseEconomyOn(true))
        for (stored in listOf(null, 1, "true")) assertEquals(false, parseEconomyOn(stored))
    }
}
