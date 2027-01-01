package com.fariq.dualcam

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.roundToInt

class FramingTest {
    private val fourByThree = PixelSize(2560, 1920)
    private val fullHd = PixelSize(1920, 1080)

    @Test
    fun `sumber 4 banding 3 memberi dua area 16 banding 9`() {
        assertEquals(PixelSize(1440, 2560), cutPixels(fourByThree, lengthwiseCrop(fourByThree)))
        assertEquals(PixelSize(1920, 1080), cutPixels(fourByThree, crosswiseCrop(fourByThree)))
    }

    @Test
    fun `sumber 1080p memakai seluruh panjang`() {
        assertEquals(PixelSize(1080, 1920), cutPixels(fullHd, lengthwiseCrop(fullHd)))
        assertEquals(PixelSize(1080, 608), cutPixels(fullHd, crosswiseCrop(fullHd)))
    }

    @Test
    fun `area fisik tetap, hasilnya yang bertukar`() {
        val sideways = HoldOrientation.TOP_LEFT
        val upright = HoldOrientation.UPRIGHT
        assertEquals(lengthwiseCrop(fourByThree), landscapeCrop(fourByThree, sideways))
        assertEquals(crosswiseCrop(fourByThree), portraitCrop(fourByThree, sideways))
        assertEquals(crosswiseCrop(fourByThree), landscapeCrop(fourByThree, upright))
        assertEquals(lengthwiseCrop(fourByThree), portraitCrop(fourByThree, upright))
    }

    @Test
    fun `video memanjang selalu 1080p`() {
        val landscape = videoSize(fullHd, isPortrait = false, HoldOrientation.TOP_RIGHT)
        val portrait = videoSize(fullHd, isPortrait = true, HoldOrientation.UPRIGHT)
        assertEquals(PixelSize(1920, 1080) to 16_000_000, landscape.pixels to landscape.bitrate)
        assertEquals(PixelSize(1080, 1920) to 16_000_000, portrait.pixels to portrait.bitrate)
    }

    @Test
    fun `video melintang 1080p hanya kalau sisi pendek sumber cukup, dengan cadangan kecil`() {
        val sharp = videoSize(fourByThree, isPortrait = true, HoldOrientation.TOP_LEFT)
        assertEquals(PixelSize(1080, 1920) to 10_000_000, sharp.pixels to sharp.bitrate)
        assertEquals(PixelSize(608, 1080), sharp.fallback?.pixels)

        val compact = videoSize(fullHd, isPortrait = false, HoldOrientation.UPRIGHT)
        assertEquals(PixelSize(1080, 608) to 5_000_000, compact.pixels to compact.bitrate)
        assertEquals(null, compact.fallback)
    }

    @Test
    fun `bitrate rekaman mengikuti sumber`() {
        val audio = 2 * Config.AUDIO_BITRATE
        assertEquals(26_000_000 + audio, recordingBitrate(fourByThree, HoldOrientation.UPRIGHT))
        assertEquals(21_000_000 + audio, recordingBitrate(fullHd, HoldOrientation.UPRIGHT))
    }

    // Crop dinyatakan di sumbu HP: melintang = sisi pendek sumber, memanjang = sisi panjang
    private fun cutPixels(source: PixelSize, crop: CenterCrop) =
        PixelSize((source.height * crop.across).roundToInt(), (source.width * crop.along).roundToInt())
}
