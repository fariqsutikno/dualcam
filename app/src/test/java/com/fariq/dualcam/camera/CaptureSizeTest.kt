package com.fariq.dualcam.camera

import com.fariq.dualcam.PixelSize
import org.junit.Assert.assertEquals
import org.junit.Test

private const val FAST_NS = 33_333_333L
private const val SLOW_NS = 66_666_666L

class CaptureSizeTest {
    private val uhd = PixelSize(3840, 2160)
    private val sharp = PixelSize(2560, 1920)
    private val fullHd = PixelSize(1920, 1080)
    private val hd = PixelSize(1280, 720)
    private val vga = PixelSize(640, 480)

    private fun fast(vararg sizes: PixelSize) = sizes.map { StreamSize(it, FAST_NS) }

    @Test
    fun `sumber tajam terkecil dulu, lalu 1080p dan satu di bawahnya`() {
        val available = fast(uhd, PixelSize(4000, 3000), sharp, fullHd, PixelSize(2400, 1080), hd, vga)
        assertEquals(listOf(sharp, uhd, fullHd, hd), rankStreamSizes(available))
    }

    @Test
    fun `HP dengan 4K saja`() =
        assertEquals(listOf(uhd, fullHd, hd), rankStreamSizes(fast(uhd, fullHd, hd)))

    @Test
    fun `HP dengan 1080p saja`() = assertEquals(listOf(fullHd, vga), rankStreamSizes(fast(fullHd, vga)))

    @Test
    fun `tanpa 1080p 30 fps turun ke ukuran di bawahnya`() {
        val available = listOf(StreamSize(sharp, SLOW_NS), StreamSize(fullHd, SLOW_NS)) + fast(hd, vga)
        assertEquals(listOf(hd), rankStreamSizes(available))
    }

    @Test
    fun `foto terbesar berasio sama dan paling besar 16 MP`() {
        val jpegs = listOf(PixelSize(8000, 6000), PixelSize(4080, 3072), PixelSize(4000, 2250), sharp)
        assertEquals(PixelSize(4080, 3072), choosePhotoSize(jpegs, sharp))
        assertEquals(PixelSize(4000, 2250), choosePhotoSize(jpegs, fullHd))
        assertEquals(null, choosePhotoSize(listOf(PixelSize(8000, 6000)), sharp))
    }

    @Test
    fun `sesi dengan foto dicoba dulu, lalu tanpa foto`() {
        val jpeg = PixelSize(4000, 3000)
        assertEquals(
            listOf(SessionSizes(sharp, jpeg), SessionSizes(sharp, null), SessionSizes(fullHd, null)),
            rankSessions(fast(sharp, fullHd), listOf(jpeg)),
        )
    }

    @Test
    fun `fps yang ditawarkan harus rentang tetap dan sanggup dijalankan ukuran sumber`() {
        assertEquals(listOf(24, 30), selectableFps(listOf(15, 24, 30, 60), FAST_NS))
        assertEquals(listOf(30, 60), selectableFps(listOf(30, 60), 16_666_666L))
        assertEquals(listOf(30, 60), selectableFps(listOf(30, 60), 0L))
        // 30 selalu ada, walau HP tidak melaporkannya
        assertEquals(listOf(30), selectableFps(emptyList(), FAST_NS))
    }

    @Test
    fun `hemat mulai dari 1080p lalu satu di bawahnya`() {
        assertEquals(listOf(fullHd, hd), rankStreamSizes(fast(uhd, sharp, fullHd, hd, vga), isEconomy = true))
        assertEquals(listOf(hd), rankStreamSizes(fast(sharp, hd), isEconomy = true))
        assertEquals(
            listOf(SessionSizes(fullHd, null), SessionSizes(hd, null)),
            rankSessions(fast(sharp, fullHd, hd), emptyList(), isEconomy = true),
        )
    }

    @Test
    fun `hemat tanpa 1080p maupun yang lebih kecil memakai urutan otomatis`() =
        assertEquals(listOf(sharp, uhd), rankStreamSizes(fast(uhd, sharp), isEconomy = true))
}
