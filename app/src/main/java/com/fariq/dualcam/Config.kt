package com.fariq.dualcam

/** Semua angka yang boleh diutak-atik ada di sini. */
object Config {
    const val CAMERA_WIDTH = 1920
    const val CAMERA_HEIGHT = 1080

    const val LANDSCAPE_WIDTH = 1920
    const val LANDSCAPE_HEIGHT = 1080
    const val LANDSCAPE_BITRATE = 12_000_000

    const val PORTRAIT_WIDTH = 608
    const val PORTRAIT_HEIGHT = 1080
    const val PORTRAIT_BITRATE = 5_000_000

    const val FPS = 30
    const val AUDIO_SAMPLE_RATE = 44_100
    const val AUDIO_BITRATE = 128_000

    /** Semua track di kedua file; audio ditulis ke masing-masing file. */
    const val TOTAL_BITRATE = LANDSCAPE_BITRATE + PORTRAIT_BITRATE + 2 * AUDIO_BITRATE

    /** Lebar area portrait dibanding lebar frame landscape. */
    const val PORTRAIT_CROP =
        (PORTRAIT_WIDTH.toFloat() / PORTRAIT_HEIGHT) / (LANDSCAPE_WIDTH.toFloat() / LANDSCAPE_HEIGHT)
}
