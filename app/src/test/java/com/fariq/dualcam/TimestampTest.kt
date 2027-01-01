package com.fariq.dualcam

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Lebih lebar dari huruf angka tebal mana pun, dalam satuan ukuran huruf
private const val WIDEST_GLYPH_EM = 0.7f

class TimestampTest {
    private val jakarta = TimeZone.getTimeZone("Asia/Jakarta")

    @Test
    fun `format tanggal dan jam setempat dengan angka Latin`() {
        assertEquals("02/01/2027 07:04:05", formatTimestamp(1_798_848_245_000, jakarta))
    }

    @Test
    fun `ukuran huruf dan jarak tepi dihitung dari sisi pendek`() {
        assertEquals(TimestampLayout(textSizePx = 45f), timestampLayout(PixelSize(1920, 1080)))
        assertEquals(timestampLayout(PixelSize(1920, 1080)), timestampLayout(PixelSize(1080, 1920)))
        assertEquals(45f, timestampLayout(PixelSize(1920, 1080)).marginPx, 0f)
    }

    @Test
    fun `seluruh tulisan muat di semua ukuran hasil`() {
        val outputs = listOf(
            PixelSize(1920, 1080), PixelSize(1080, 1920), PixelSize(1080, 608), PixelSize(608, 1080),
            PixelSize(3840, 2160), PixelSize(1688, 3000),
        )
        val characters = formatTimestamp(0, jakarta).length
        for (output in outputs) {
            val layout = timestampLayout(output)
            val textWidth = characters * WIDEST_GLYPH_EM * layout.textSizePx
            assertTrue("$output lebar", textWidth + 2 * layout.marginPx <= output.width)
            assertTrue("$output tinggi", layout.textSizePx + layout.marginPx <= output.height)
        }
    }

    @Test
    fun `watermark di atas tanggal dan tanggal ikut pojoknya`() {
        val both = Stamp(isDated = true, watermark = "St. Gubeng", watermarkCorner = StampCorner.TOP_RIGHT)
        assertEquals(listOf("St. Gubeng", "02/01/2027 07:04:05"), both.lines(1_798_848_245_000, jakarta))
        assertEquals(StampCorner.TOP_RIGHT, both.corner)
        assertEquals(StampCorner.BOTTOM_LEFT, both.copy(watermark = "").corner)
        assertEquals(listOf("St. Gubeng"), both.copy(isDated = false).lines(0, jakarta))
        assertTrue(Stamp().isEmpty)
    }

    @Test
    fun `huruf hanya mengecil kalau lebih lebar dari hasil dikurangi jarak tepi`() {
        val layout = TimestampLayout(textSizePx = 45f)
        assertEquals(layout, layout.shrunkToFit(widestPx = 990f, outputWidthPx = 1080))
        val shrunk = layout.shrunkToFit(widestPx = 1980f, outputWidthPx = 1080)
        assertEquals(22.5f, shrunk.textSizePx, 0.001f)
        assertEquals(45f, shrunk.marginPx, 0f)
    }

    @Test
    fun `dua baris menempel di pojok atas atau bawah`() {
        val layout = TimestampLayout(textSizePx = 10f)
        assertEquals(43, layout.blockHeightPx(lineCount = 2))
        assertEquals(977f, layout.baselinePx(0, 2, 1000, StampCorner.BOTTOM_LEFT), 0.001f)
        assertEquals(990f, layout.baselinePx(1, 2, 1000, StampCorner.BOTTOM_LEFT), 0.001f)
        assertEquals(20f, layout.baselinePx(0, 2, 1000, StampCorner.TOP_LEFT), 0.001f)
        assertEquals(33f, layout.baselinePx(1, 2, 1000, StampCorner.TOP_LEFT), 0.001f)
    }
}
