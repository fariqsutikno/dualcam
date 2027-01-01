package com.fariq.dualcam

import com.fariq.dualcam.HoldOrientation.TOP_LEFT
import com.fariq.dualcam.HoldOrientation.TOP_RIGHT
import com.fariq.dualcam.HoldOrientation.UPRIGHT
import org.junit.Assert.assertEquals
import org.junit.Test

class HoldOrientationTest {
    @Test
    fun `sekitar 45 derajat mempertahankan arah lama`() {
        assertEquals(UPRIGHT, nextHoldOrientation(UPRIGHT, 44))
        assertEquals(UPRIGHT, nextHoldOrientation(UPRIGHT, 46))
        assertEquals(TOP_RIGHT, nextHoldOrientation(TOP_RIGHT, 44))
    }

    @Test
    fun `dalam 30 derajat dari arah baru berpindah`() {
        assertEquals(TOP_RIGHT, nextHoldOrientation(UPRIGHT, 60))
        assertEquals(TOP_LEFT, nextHoldOrientation(UPRIGHT, 270))
        assertEquals(UPRIGHT, nextHoldOrientation(TOP_LEFT, 350))
    }

    @Test
    fun `HP telentang mempertahankan arah terakhir`() =
        assertEquals(TOP_LEFT, nextHoldOrientation(TOP_LEFT, -1))
}
