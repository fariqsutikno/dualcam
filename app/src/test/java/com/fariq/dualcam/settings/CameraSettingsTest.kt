package com.fariq.dualcam.settings

import com.fariq.dualcam.StampCorner
import com.fariq.dualcam.camera.FpsChoice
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
    fun `angka dari versi lama tetap terbaca dan selain itu Auto`() {
        assertEquals(FpsChoice(60), parseFps(60))
        assertEquals(FpsChoice(30), parseFps(30))
        for (stored in listOf(null, 15, "60", true)) assertEquals(FpsChoice.AUTO, parseFps(stored))
    }

    @Test
    fun `mode awalnya VIDEO dan pilihan tersimpan dibaca kembali`() {
        assertEquals(ShootMode.PHOTO, parseShootMode("PHOTO"))
        for (stored in listOf(null, 0, "foto", true)) assertEquals(ShootMode.VIDEO, parseShootMode(stored))
    }

    @Test
    fun `watermark satu baris paling panjang 40 karakter`() {
        assertEquals("KA Argo Bromo, St. Gubeng", parseWatermarkText("  KA Argo Bromo,\nSt. Gubeng "))
        assertEquals("a".repeat(40), parseWatermarkText("a".repeat(45)))
        for (stored in listOf(null, 1, "   ")) assertEquals("", parseWatermarkText(stored))
    }

    @Test
    fun `pojok watermark awalnya kiri bawah`() {
        assertEquals(StampCorner.TOP_RIGHT, parseStampCorner("TOP_RIGHT"))
        for (stored in listOf(null, 1, "atas")) assertEquals(StampCorner.BOTTOM_LEFT, parseStampCorner(stored))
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
