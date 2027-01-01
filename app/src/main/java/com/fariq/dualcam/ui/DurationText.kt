package com.fariq.dualcam.ui

import java.util.Locale

private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3600

/** "mm:ss", atau "j:mm:ss" mulai dari satu jam. */
fun formatDuration(seconds: Long): String {
    val hours = seconds / SECONDS_PER_HOUR
    val minutesAndSeconds = String.format(
        Locale.ROOT, "%02d:%02d", seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE,
    )
    return if (hours == 0L) minutesAndSeconds else "$hours:$minutesAndSeconds"
}
