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
}
