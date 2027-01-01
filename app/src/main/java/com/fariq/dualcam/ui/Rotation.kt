package com.fariq.dualcam.ui

import android.view.View

private const val FULL_TURN_DEGREES = 360f
const val ROTATE_DURATION_MS = 200L

/** Sudut tujuan yang setara dengan [toDegrees] dan paling dekat dari [fromDegrees]. */
fun nearestRotation(fromDegrees: Float, toDegrees: Int): Float {
    val turn = ((toDegrees - fromDegrees) % FULL_TURN_DEGREES + FULL_TURN_DEGREES) % FULL_TURN_DEGREES
    return fromDegrees + if (turn > FULL_TURN_DEGREES / 2) turn - FULL_TURN_DEGREES else turn
}

fun View.turnTo(degrees: Int) {
    animate().rotation(nearestRotation(rotation, degrees)).setDuration(ROTATE_DURATION_MS)
}
