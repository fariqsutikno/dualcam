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
}
