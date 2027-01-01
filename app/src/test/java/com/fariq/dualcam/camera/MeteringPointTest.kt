package com.fariq.dualcam.camera

import com.fariq.dualcam.PixelSize
import org.junit.Assert.assertEquals
import org.junit.Test

class MeteringPointTest {
    private val array = PixelSize(4096, 3072)
    private val fullArray = ArrayRect(0, 0, 4096, 3072)
    private val fourByThree = PixelSize(2560, 1920)

    private fun meter(
        x: Float,
        y: Float,
        sensorOrientation: Int = 90,
        stream: PixelSize = fourByThree,
        region: ArrayRect = fullArray,
    ) = meteringRect(x, y, sensorOrientation, stream, region)

    @Test
    fun `pojok kiri atas layar di sensor 90 dan 270`() {
        assertEquals(ArrayRect(0, 2688, 384, 384), meter(0f, 0f))
        assertEquals(ArrayRect(3712, 0, 384, 384), meter(0f, 0f, sensorOrientation = 270))
    }

    @Test
    fun `pojok kanan atas layar di sensor 90 dan 270`() {
        assertEquals(ArrayRect(0, 0, 384, 384), meter(1f, 0f))
        assertEquals(ArrayRect(3712, 2688, 384, 384), meter(1f, 0f, sensorOrientation = 270))
    }

    @Test
    fun `sensor 0 dan 180`() {
        assertEquals(ArrayRect(0, 0, 384, 384), meter(0f, 0f, sensorOrientation = 0))
        assertEquals(ArrayRect(3712, 2688, 384, 384), meter(0f, 0f, sensorOrientation = 180))
    }

    @Test
    fun `titik tengah`() = assertEquals(ArrayRect(1856, 1344, 384, 384), meter(0.5f, 0.5f))

    @Test
    fun `sumber 16 banding 9 memotong atas bawah sensor 4 banding 3`() =
        assertEquals(ArrayRect(3808, 384, 288, 288), meter(1f, 1f, stream = PixelSize(3840, 2160)))

    @Test
    fun `zoom lewat crop region`() {
        val region = cropRegion(array, 2f)
        assertEquals(ArrayRect(1024, 768, 2048, 1536), region)
        assertEquals(ArrayRect(1952, 1440, 192, 192), meter(0.5f, 0.5f, region = region))
        assertEquals(ArrayRect(1024, 2112, 192, 192), meter(0f, 0f, region = region))
    }

    @Test
    fun `titik di luar layar dijepit`() = assertEquals(meter(0f, 1f), meter(-1f, 2f))
}
