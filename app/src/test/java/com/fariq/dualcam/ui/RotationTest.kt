package com.fariq.dualcam.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RotationTest {
    @Test fun `berputar lewat jalan terpendek`() {
        assertEquals(-90f, nearestRotation(0f, 270))
        assertEquals(360f, nearestRotation(270f, 0))
        assertEquals(90f, nearestRotation(0f, 90))
        assertEquals(-180f, nearestRotation(-90f, 180))
    }
}
