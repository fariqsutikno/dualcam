package com.fariq.dualcam.photo

import com.fariq.dualcam.FramePosition
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.HoldOrientation.TOP_LEFT
import com.fariq.dualcam.HoldOrientation.TOP_RIGHT
import com.fariq.dualcam.HoldOrientation.UPRIGHT
import com.fariq.dualcam.HoldOrientation.UPSIDE_DOWN
import com.fariq.dualcam.PixelSize
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoPairTest {
    private val jpeg = PixelSize(4000, 3000)

    private fun region(stored: PixelSize, rotationToNatural: Int, hold: HoldOrientation, isPortrait: Boolean) =
        photoRegion(stored, rotationToNatural, hold, isPortrait, FramePosition())

    @Test
    fun `sensor 90 derajat di empat posisi`() {
        // Memanjang 16:9 sepanjang sensor, melintang selebar sisi pendeknya
        assertEquals(PhotoRegion(0, 375, 4000, 2250, 0), region(jpeg, 90, TOP_LEFT, isPortrait = false))
        assertEquals(PhotoRegion(1156, 0, 1688, 3000, 0), region(jpeg, 90, TOP_LEFT, isPortrait = true))
        assertEquals(PhotoRegion(1156, 0, 1688, 3000, 90), region(jpeg, 90, UPRIGHT, isPortrait = false))
        assertEquals(PhotoRegion(0, 375, 4000, 2250, 90), region(jpeg, 90, UPRIGHT, isPortrait = true))
        assertEquals(PhotoRegion(0, 375, 4000, 2250, 180), region(jpeg, 90, TOP_RIGHT, isPortrait = false))
        assertEquals(PhotoRegion(1156, 0, 1688, 3000, 270), region(jpeg, 90, UPSIDE_DOWN, isPortrait = false))
    }

    @Test
    fun `sensor 270 derajat memotong sama tetapi memutar terbalik`() {
        assertEquals(PhotoRegion(0, 375, 4000, 2250, 180), region(jpeg, 270, TOP_LEFT, isPortrait = false))
        assertEquals(PhotoRegion(0, 375, 4000, 2250, 0), region(jpeg, 270, TOP_RIGHT, isPortrait = false))
        assertEquals(PhotoRegion(1156, 0, 1688, 3000, 270), region(jpeg, 270, UPRIGHT, isPortrait = false))
        assertEquals(PhotoRegion(1156, 0, 1688, 3000, 90), region(jpeg, 270, UPSIDE_DOWN, isPortrait = false))
    }

    @Test
    fun `gambar yang sudah berdiri dipotong mengikuti sumbunya`() {
        assertEquals(PhotoRegion(375, 0, 2250, 4000, 270), region(PixelSize(3000, 4000), 0, TOP_LEFT, isPortrait = false))
    }

    // Memanjang ke kanan badan HP, melintang ke atasnya
    private val offCentre = FramePosition(lengthwise = 1f, crosswise = -0.5f)

    @Test
    fun `area memanjang yang digeser mengikuti putaran sensor`() {
        fun lengthwise(stored: PixelSize, rotation: Int) =
            photoRegion(stored, rotation, UPRIGHT, isPortrait = true, offCentre).run { left to top }
        val upright = PixelSize(3000, 4000)
        assertEquals(750 to 0, lengthwise(upright, 0))
        assertEquals(0 to 0, lengthwise(jpeg, 90))
        assertEquals(0 to 0, lengthwise(upright, 180))
        assertEquals(0 to 750, lengthwise(jpeg, 270))
    }

    @Test
    fun `area melintang yang digeser mengikuti putaran sensor`() {
        fun crosswise(stored: PixelSize, rotation: Int) =
            photoRegion(stored, rotation, UPRIGHT, isPortrait = false, offCentre).run { left to top }
        val upright = PixelSize(3000, 4000)
        assertEquals(0 to 578, crosswise(upright, 0))
        assertEquals(578 to 0, crosswise(jpeg, 90))
        assertEquals(0 to 1734, crosswise(upright, 180))
        assertEquals(1734 to 0, crosswise(jpeg, 270))
    }

    @Test
    fun `cara memegang HP tidak menggeser potongan`() {
        val held = photoRegion(jpeg, 90, TOP_LEFT, isPortrait = false, offCentre)
        val upright = photoRegion(jpeg, 90, UPRIGHT, isPortrait = true, offCentre)
        assertEquals(upright.left to upright.top, held.left to held.top)
    }

    @Test
    fun `potongan tidak pernah keluar dari gambar`() {
        val positions = listOf(-1f, 0f, 1f).flatMap { x -> listOf(-1f, 0f, 1f).map { FramePosition(x, it) } }
        val sizes = listOf(jpeg, PixelSize(4080, 3072), PixelSize(1920, 1080), PixelSize(3001, 2999))
        for (stored in sizes) for (rotation in 0..270 step 90) for (hold in HoldOrientation.entries) {
            for (isPortrait in listOf(false, true)) for (position in positions) {
                val area = photoRegion(stored, rotation, hold, isPortrait, position)
                assert(area.left >= 0 && area.top >= 0) { "$stored $rotation $hold $area" }
                assert(area.left + area.width <= stored.width) { "$stored $rotation $hold $area" }
                assert(area.top + area.height <= stored.height) { "$stored $rotation $hold $area" }
            }
        }
    }

    @Test
    fun `foto dari frame memakai piksel asli sumber`() {
        val source = PixelSize(2560, 1920)
        assertEquals(PixelSize(2560, 1440), framePhotoSize(source, TOP_LEFT, isPortrait = false))
        assertEquals(PixelSize(1080, 1920), framePhotoSize(source, TOP_LEFT, isPortrait = true))
        assertEquals(PixelSize(1920, 1080), framePhotoSize(source, UPRIGHT, isPortrait = false))
        assertEquals(PixelSize(1440, 2560), framePhotoSize(source, UPRIGHT, isPortrait = true))
    }
}
