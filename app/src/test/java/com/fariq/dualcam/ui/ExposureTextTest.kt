package com.fariq.dualcam.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ExposureTextTest {
    @Test fun `EV ditulis dengan tanda dan koma`() {
        assertEquals("+0,7", formatExposure(2, 1f / 3))
        assertEquals("-1,3", formatExposure(-4, 1f / 3))
        assertEquals("0,0", formatExposure(0, 1f / 3))
        assertEquals("+2,0", formatExposure(4, 0.5f))
    }

    @Test
    fun `shutter ditulis sebagai pecahan dan ISO dengan namanya`() {
        assertEquals("1/500", formatShutter(2_000_000L))
        assertEquals("1/30", formatShutter(33_333_333L))
        assertEquals("ISO 800", formatIso(800))
    }
}
