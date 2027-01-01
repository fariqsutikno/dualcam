package com.fariq.dualcam.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class FpsChoiceTest {
    // Rentang Redmi 13C
    private val reported = listOf(5..15, 15..15, 10..20, 20..20, 5..24, 24..24, 15..30, 30..30)

    @Test
    fun `Auto memilih batas atas 30 dengan batas bawah terkecil yang masih 15`() {
        assertEquals(15..30, chooseAeFpsRange(FpsChoice.AUTO, reported))
        assertEquals(20..30, chooseAeFpsRange(FpsChoice.AUTO, listOf(7..30, 30..30, 20..30)))
    }

    @Test
    fun `tanpa rentang longgar Auto sama dengan 30 tetap`() {
        assertEquals(30..30, chooseAeFpsRange(FpsChoice.AUTO, listOf(7..30, 30..30)))
        assertEquals(null, chooseAeFpsRange(FpsChoice.AUTO, listOf(7..30, 60..60)))
    }

    @Test
    fun `angka hanya memakai rentang tetap yang dilaporkan`() {
        assertEquals(24..24, chooseAeFpsRange(FpsChoice(24), reported))
        assertEquals(null, chooseAeFpsRange(FpsChoice(60), reported))
    }

    @Test
    fun `encoder untuk Auto memakai 30`() {
        assertEquals(30, FpsChoice.AUTO.encoderFps)
        assertEquals(24, FpsChoice(24).encoderFps)
    }
}
