package com.fariq.dualcam.viewer

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class MomentTextTest {
    private val takenAt = LocalDateTime.of(2027, 8, 2, 4, 5)

    @Test
    fun `tanggal berbahasa Indonesia`() = assertEquals("2 Agu 2027", formatCaptureDate(takenAt))

    @Test
    fun `jam dengan titik`() = assertEquals("04.05", formatCaptureTime(takenAt))
}
