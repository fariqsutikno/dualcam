package com.fariq.dualcam.gl

import org.junit.Assert.assertEquals
import org.junit.Test

private const val TOLERANCE = 0.0001f

class SourceCropTest {
    @Test
    fun `sumber 16 banding 9 dipakai penuh`() = assertCrop(1f, 1f, cropToLandscape(1920, 1080))

    @Test
    fun `sumber 4 banding 3 dipotong atas bawah`() = assertCrop(1f, 0.75f, cropToLandscape(1280, 960))

    @Test
    fun `sumber lebih lebar dipotong kiri kanan`() = assertCrop(0.8f, 1f, cropToLandscape(2400, 1080))

    private fun assertCrop(x: Float, y: Float, actual: SourceCrop) {
        assertEquals(x, actual.x, TOLERANCE)
        assertEquals(y, actual.y, TOLERANCE)
    }
}
