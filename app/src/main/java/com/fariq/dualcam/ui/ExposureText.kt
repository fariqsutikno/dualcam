package com.fariq.dualcam.ui

import kotlin.math.roundToInt

private const val TENTHS = 10

/** "+0,7", "-1,3", atau "0,0". */
fun formatExposure(step: Int, stepEv: Float): String {
    // Dibulatkan dulu supaya tidak muncul "-0,0"
    val tenths = (step * stepEv * TENTHS).roundToInt()
    val sign = if (tenths > 0) "+" else ""
    return sign + String.format(INDONESIAN, "%.1f", tenths.toFloat() / TENTHS)
}
