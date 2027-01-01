package com.fariq.dualcam

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil

private const val SHORT_SIDE_PER_TEXT_SIZE = 24f
private const val LINE_HEIGHT_PER_TEXT_SIZE = 1.3f
const val MAX_WATERMARK_LENGTH = 40

enum class StampCorner(val isRight: Boolean, val isBottom: Boolean) {
    TOP_LEFT(false, false),
    TOP_RIGHT(true, false),
    BOTTOM_LEFT(false, true),
    BOTTOM_RIGHT(true, true),
}

/** Yang dicetak ke foto dan video: watermark di atas tanggal, satu atau dua baris. */
data class Stamp(
    val isDated: Boolean = false,
    val watermark: String = "",
    val watermarkCorner: StampCorner = StampCorner.BOTTOM_LEFT,
) {
    val isEmpty: Boolean get() = !isDated && watermark.isEmpty()

    // Tanggal ikut pojok watermark; sendirian tetap di kiri bawah
    val corner: StampCorner get() = if (watermark.isEmpty()) StampCorner.BOTTOM_LEFT else watermarkCorner

    fun lines(timeMs: Long, zone: TimeZone = TimeZone.getDefault()): List<String> = listOfNotNull(
        watermark.ifEmpty { null },
        if (isDated) formatTimestamp(timeMs, zone) else null,
    )
}

/** Dihitung dari sisi pendek supaya ukurannya sama di landscape dan portrait. */
data class TimestampLayout(val textSizePx: Float, val marginPx: Float = textSizePx) {
    /** Huruf mengecil kalau baris terlebar, [widestPx] pada ukuran ini, tidak muat di antara jarak tepi. */
    fun shrunkToFit(widestPx: Float, outputWidthPx: Int): TimestampLayout {
        val availablePx = outputWidthPx - 2 * marginPx
        return if (widestPx <= availablePx) this else copy(textSizePx = textSizePx * availablePx / widestPx)
    }

    /** Tinggi blok tulisan berikut jarak tepinya. */
    fun blockHeightPx(lineCount: Int): Int =
        ceil(2 * marginPx + textSizePx * (1 + (lineCount - 1) * LINE_HEIGHT_PER_TEXT_SIZE)).toInt()

    /** Garis dasar baris ke-[line] (dari atas) di kanvas setinggi [canvasHeightPx]. */
    fun baselinePx(line: Int, lineCount: Int, canvasHeightPx: Int, corner: StampCorner): Float {
        val lineHeightPx = textSizePx * LINE_HEIGHT_PER_TEXT_SIZE
        return if (corner.isBottom) {
            canvasHeightPx - marginPx - (lineCount - 1 - line) * lineHeightPx
        } else {
            marginPx + textSizePx + line * lineHeightPx
        }
    }
}

fun timestampLayout(output: PixelSize) =
    TimestampLayout(minOf(output.width, output.height) / SHORT_SIDE_PER_TEXT_SIZE)

// Locale.US supaya angkanya selalu Latin
fun formatTimestamp(timeMs: Long, zone: TimeZone = TimeZone.getDefault()): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).apply { timeZone = zone }.format(Date(timeMs))
