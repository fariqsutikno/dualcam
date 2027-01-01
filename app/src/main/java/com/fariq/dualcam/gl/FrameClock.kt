package com.fariq.dualcam.gl

// Encoder dan MP4 memakai mikrodetik, jadi selisih yang lebih kecil akan terbaca sama
private const val MIN_FRAME_STEP_NS = 1_000L

/**
 * Waktu frame satu rekaman: selisih antarframe dari jam kamera, basisnya System.nanoTime()
 * seperti audio.
 */
class FrameClock {
    private var offsetNs: Long? = null
    private var lastNs = 0L

    /** @param capturedNs SurfaceTexture.timestamp; 0 kalau kamera tidak mengisinya. */
    fun timeNs(capturedNs: Long, nowNs: Long): Long {
        val frameNs = if (capturedNs == 0L) {
            nowNs
        } else {
            capturedNs + (offsetNs ?: (nowNs - capturedNs).also { offsetNs = it })
        }
        lastNs = maxOf(frameNs, lastNs + MIN_FRAME_STEP_NS)
        return lastNs
    }
}
