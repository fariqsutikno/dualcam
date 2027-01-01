package com.fariq.dualcam

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val SHORT_SIDE_PER_TEXT_SIZE = 24f

/** Dihitung dari sisi pendek supaya seluruh tulisan muat juga di portrait. */
data class TimestampLayout(val textSizePx: Float) {
    /** Jarak dari tepi kiri ke awal tulisan dan dari tepi bawah ke garis dasarnya. */
    val marginPx: Float get() = textSizePx
}

fun timestampLayout(output: PixelSize) =
    TimestampLayout(minOf(output.width, output.height) / SHORT_SIDE_PER_TEXT_SIZE)

// Locale.US supaya angkanya selalu Latin
fun formatTimestamp(timeMs: Long, zone: TimeZone = TimeZone.getDefault()): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).apply { timeZone = zone }.format(Date(timeMs))
