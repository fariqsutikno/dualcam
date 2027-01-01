package com.fariq.dualcam.storage

import android.os.Environment
import android.os.StatFs

const val MIN_FREE_TO_START_BYTES = 500_000_000L
const val MIN_FREE_TO_CONTINUE_BYTES = 200_000_000L

/** @param totalBitrate bit per detik, semua track di semua file. */
fun remainingRecordingSeconds(freeBytes: Long, totalBitrate: Int): Long =
    (freeBytes - MIN_FREE_TO_CONTINUE_BYTES).coerceAtLeast(0) * Byte.SIZE_BITS / totalBitrate

/** Sisa memori di penyimpanan tempat video disimpan. */
fun freeVideoBytes(): Long = StatFs(Environment.getExternalStorageDirectory().path).availableBytes
