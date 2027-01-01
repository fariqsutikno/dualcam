package com.fariq.dualcam.ui

private const val LOW_RECORDING_SECONDS = 30 * 60L
private const val SECONDS_PER_MINUTE = 60L
private const val LOW_BATTERY_PERCENT = 15

/** Menit rekaman yang tersisa untuk peringatan; null selama masih aman. */
fun lowStorageMinutes(remainingSeconds: Long): Long? =
    (remainingSeconds / SECONDS_PER_MINUTE).takeIf { remainingSeconds < LOW_RECORDING_SECONDS }

fun isBatteryLow(percent: Int, isPluggedIn: Boolean) = !isPluggedIn && percent <= LOW_BATTERY_PERCENT
