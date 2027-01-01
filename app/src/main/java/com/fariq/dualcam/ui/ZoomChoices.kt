package com.fariq.dualcam.ui

import java.util.Locale

private val ZOOM_PRESETS = listOf(1f, 2f, 5f, 10f)
// Cubitan jarang berhenti tepat di angka tombol
private const val ZOOM_SNAP = 0.05f
internal val INDONESIAN = Locale("id", "ID")

/** Kosong kalau HP tidak bisa zoom. Minimum di bawah 1x (lensa lebar) ikut jadi pilihan. */
fun zoomChoices(range: ClosedFloatingPointRange<Float>): List<Float> {
    if (range.endInclusive <= range.start) return emptyList()
    val wide = listOf(range.start).filter { it < ZOOM_PRESETS.first() }
    return wide + ZOOM_PRESETS.filter { it in range }
}

/** Tombol yang mewakili [ratio]: pilihan terbesar yang tidak melebihinya. */
fun chosenZoomIndex(choices: List<Float>, ratio: Float): Int =
    choices.indexOfLast { it <= ratio + ZOOM_SNAP }.coerceAtLeast(0)

fun formatZoom(ratio: Float): String = String.format(INDONESIAN, "%.1f", ratio).removeSuffix(",0")
