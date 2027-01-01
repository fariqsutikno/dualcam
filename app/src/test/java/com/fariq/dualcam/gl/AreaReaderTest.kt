package com.fariq.dualcam.gl

import com.fariq.dualcam.PixelSize
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.nio.ByteBuffer

class AreaReaderTest {
    private val size = PixelSize(2, 2)
    private val packed = ByteArray(16) { it.toByte() }

    private fun copy(source: ByteArray, rowStride: Int, pixelStride: Int): ByteArray {
        val destination = ByteBuffer.allocate(16)
        copyPackedPixels(ByteBuffer.wrap(source), rowStride, pixelStride, size, destination)
        return destination.array()
    }

    @Test
    fun copiesPackedRows() {
        assertArrayEquals(packed, copy(packed, rowStride = 8, pixelStride = 4))
    }

    @Test
    fun dropsRowPaddingEvenWhenLastRowHasNone() {
        val padded = packed.copyOfRange(0, 8) + ByteArray(4) { -1 } + packed.copyOfRange(8, 16)
        assertArrayEquals(packed, copy(padded, rowStride = 12, pixelStride = 4))
    }

    @Test
    fun dropsPixelPadding() {
        val spread = ByteArray(32) { -1 }
        for (pixel in 0 until 4) packed.copyInto(spread, pixel * 8, pixel * 4, pixel * 4 + 4)
        assertArrayEquals(packed, copy(spread, rowStride = 16, pixelStride = 8))
    }
}
