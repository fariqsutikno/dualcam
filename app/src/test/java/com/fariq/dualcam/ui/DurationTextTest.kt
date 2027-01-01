package com.fariq.dualcam.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationTextTest {
    @Test
    fun `di bawah satu jam`() = assertEquals("02:05", formatDuration(125))

    @Test
    fun `di atas satu jam`() = assertEquals("1:01:01", formatDuration(3661))
}
