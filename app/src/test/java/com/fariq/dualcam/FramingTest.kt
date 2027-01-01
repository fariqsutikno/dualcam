package com.fariq.dualcam

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.roundToInt

private const val TOLERANCE = 0.001f

class FramingTest {
    private val fourByThree = PixelSize(2560, 1920)
    private val fullHd = PixelSize(1920, 1080)
    private val centred = FramePosition()
    // Preview 4:3 berdiri: ruang geser memanjang 90 px, melintang 277,5 px ke tiap sisi
    private val preview = PixelSize(720, 960)
    private val snapPx = 20f

    @Test
    fun `sumber 4 banding 3 memberi dua area 16 banding 9`() {
        assertEquals(PixelSize(1440, 2560), cutPixels(fourByThree, lengthwiseCrop(fourByThree, centred)))
        assertEquals(PixelSize(1920, 1080), cutPixels(fourByThree, crosswiseCrop(fourByThree, centred)))
    }

    @Test
    fun `sumber 1080p memakai seluruh panjang`() {
        assertEquals(PixelSize(1080, 1920), cutPixels(fullHd, lengthwiseCrop(fullHd, centred)))
        assertEquals(PixelSize(1080, 608), cutPixels(fullHd, crosswiseCrop(fullHd, centred)))
    }

    @Test
    fun `area fisik tetap, hasilnya yang bertukar`() {
        val sideways = HoldOrientation.TOP_LEFT
        val upright = HoldOrientation.UPRIGHT
        assertEquals(lengthwiseCrop(fourByThree, centred), landscapeCrop(fourByThree, sideways, centred))
        assertEquals(crosswiseCrop(fourByThree, centred), portraitCrop(fourByThree, sideways, centred))
        assertEquals(crosswiseCrop(fourByThree, centred), landscapeCrop(fourByThree, upright, centred))
        assertEquals(lengthwiseCrop(fourByThree, centred), portraitCrop(fourByThree, upright, centred))
    }

    @Test
    fun `video memanjang selalu 1080p`() {
        val landscape = videoSize(fullHd, isPortrait = false, HoldOrientation.TOP_RIGHT, fps = 30)
        val portrait = videoSize(fullHd, isPortrait = true, HoldOrientation.UPRIGHT, fps = 30)
        assertEquals(PixelSize(1920, 1080) to 16_000_000, landscape.pixels to landscape.bitrate)
        assertEquals(PixelSize(1080, 1920) to 16_000_000, portrait.pixels to portrait.bitrate)
    }

    @Test
    fun `video melintang 1080p hanya kalau sisi pendek sumber cukup, dengan cadangan kecil`() {
        val sharp = videoSize(fourByThree, isPortrait = true, HoldOrientation.TOP_LEFT, fps = 30)
        assertEquals(PixelSize(1080, 1920) to 10_000_000, sharp.pixels to sharp.bitrate)
        assertEquals(PixelSize(608, 1080), sharp.fallback?.pixels)

        val compact = videoSize(fullHd, isPortrait = false, HoldOrientation.UPRIGHT, fps = 30)
        assertEquals(PixelSize(1080, 608) to 5_000_000, compact.pixels to compact.bitrate)
        assertEquals(null, compact.fallback)
    }

    @Test
    fun `bitrate rekaman mengikuti sumber`() {
        val audio = 2 * Config.AUDIO_BITRATE
        assertEquals(26_000_000 + audio, recordingBitrate(fourByThree, HoldOrientation.UPRIGHT, fps = 30))
        assertEquals(21_000_000 + audio, recordingBitrate(fullHd, HoldOrientation.UPRIGHT, fps = 30))
    }

    @Test
    fun `posisi di ujung menempelkan area ke tepi sumbernya`() {
        val start = FramePosition(lengthwise = -1f, crosswise = -1f)
        val end = FramePosition(lengthwise = 1f, crosswise = 1f)
        assertEquals(0f, lengthwiseCrop(fourByThree, start).run { centerX - across / 2 }, TOLERANCE)
        assertEquals(1f, lengthwiseCrop(fourByThree, end).run { centerX + across / 2 }, TOLERANCE)
        assertEquals(0f, crosswiseCrop(fourByThree, start).run { centerY - along / 2 }, TOLERANCE)
        assertEquals(1f, crosswiseCrop(fourByThree, end).run { centerY + along / 2 }, TOLERANCE)
    }

    @Test
    fun `tiap area hanya bergeser di sumbunya sendiri`() {
        val moved = FramePosition(lengthwise = 1f, crosswise = 1f)
        assertEquals(0.5f, lengthwiseCrop(fourByThree, moved).centerY, TOLERANCE)
        assertEquals(0.5f, crosswiseCrop(fourByThree, moved).centerX, TOLERANCE)
        assertEquals(0.5f, lengthwiseCrop(fourByThree, centred).centerX, TOLERANCE)
        assertEquals(0.5f, crosswiseCrop(fourByThree, centred).centerY, TOLERANCE)
    }

    @Test
    fun `sumber 16 banding 9 tidak memberi ruang geser memanjang`() {
        assertEquals(0.5f, lengthwiseCrop(fullHd, FramePosition(lengthwise = 1f)).centerX, TOLERANCE)
        val dragged = dragFrames(centred, isHorizontal = true, 500f, fullHd, PixelSize(720, 1280), snapPx)
        assertEquals(centred, dragged)
    }

    @Test
    fun `area mengikuti jari satu banding satu di kedua sumbu`() {
        val sideways = dragFrames(centred, isHorizontal = true, 45f, fourByThree, preview, snapPx)
        assertEquals(0.5f, sideways.lengthwise, TOLERANCE)
        assertEquals(0f, sideways.crosswise, TOLERANCE)
        val down = dragFrames(sideways, isHorizontal = false, -138.75f, fourByThree, preview, snapPx)
        assertEquals(0.5f, down.lengthwise, TOLERANCE)
        assertEquals(-0.5f, down.crosswise, TOLERANCE)
    }

    @Test
    fun `geser dijepit di kedua ujung`() {
        assertEquals(1f, dragFrames(centred, true, 5_000f, fourByThree, preview, snapPx).lengthwise, TOLERANCE)
        assertEquals(-1f, dragFrames(centred, false, -5_000f, fourByThree, preview, snapPx).crosswise, TOLERANCE)
    }

    @Test
    fun `menempel ke tengah dalam jarak tempel`() {
        val offCentre = FramePosition(lengthwise = 0.5f)
        assertEquals(0f, dragFrames(offCentre, true, -26f, fourByThree, preview, snapPx).lengthwise, 0f)
        assertEquals(0f, dragFrames(offCentre, true, -64f, fourByThree, preview, snapPx).lengthwise, 0f)
        assertEquals(-0.25f, dragFrames(offCentre, true, -67.5f, fourByThree, preview, snapPx).lengthwise, TOLERANCE)
    }

    // Crop dinyatakan di sumbu HP: melintang = sisi pendek sumber, memanjang = sisi panjang
    private fun cutPixels(source: PixelSize, crop: Crop) =
        PixelSize((source.height * crop.across).roundToInt(), (source.width * crop.along).roundToInt())

    @Test
    fun `60 fps memakai satu setengah kali bitrate, juga di ukuran cadangan`() {
        val normal = videoSize(PixelSize(2560, 1920), isPortrait = false, HoldOrientation.UPRIGHT, fps = 25)
        val fast = videoSize(PixelSize(2560, 1920), isPortrait = false, HoldOrientation.UPRIGHT, fps = 60)
        assertEquals(10_000_000, normal.bitrate)
        assertEquals(15_000_000, fast.bitrate)
        assertEquals(7_500_000, fast.fallback?.bitrate)
    }
}
