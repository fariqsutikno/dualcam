package com.fariq.dualcam

import kotlin.math.abs

private const val FULL_TURN_DEGREES = 360
// Di luar jarak ini dari arah baru, arah lama dipertahankan supaya tidak bolak-balik di 45 derajat
private const val SNAP_RANGE_DEGREES = 30

/** Cara HP dipegang. [viewRotationDegrees] membuat tulisan di layar portrait tegak ke langit. */
enum class HoldOrientation(val viewRotationDegrees: Int, val isSideways: Boolean) {
    UPRIGHT(0, false),
    TOP_LEFT(90, true),
    UPSIDE_DOWN(180, false),
    TOP_RIGHT(270, true),
}

/** @param listenerDegrees dari OrientationEventListener; -1 (ORIENTATION_UNKNOWN) saat HP telentang. */
fun nextHoldOrientation(current: HoldOrientation, listenerDegrees: Int): HoldOrientation {
    if (listenerDegrees < 0) return current
    return HoldOrientation.entries.firstOrNull {
        // Sensor menghitung berlawanan arah dengan putaran tulisan
        val distance = abs(listenerDegrees - (FULL_TURN_DEGREES - it.viewRotationDegrees) % FULL_TURN_DEGREES)
        minOf(distance, FULL_TURN_DEGREES - distance) <= SNAP_RANGE_DEGREES
    } ?: current
}
