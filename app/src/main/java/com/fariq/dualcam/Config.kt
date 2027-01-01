package com.fariq.dualcam

/** Semua angka yang boleh diutak-atik ada di sini. */
object Config {
    const val VIDEO_LONG_SIDE = 1920
    const val VIDEO_SHORT_SIDE = 1080
    const val LENGTHWISE_BITRATE = 16_000_000
    const val CROSSWISE_BITRATE = 10_000_000

    /** Video melintang untuk sumber yang sempit atau encoder yang tidak sanggup. */
    const val COMPACT_LONG_SIDE = 1080
    const val COMPACT_SHORT_SIDE = 608
    const val COMPACT_BITRATE = 5_000_000

    const val JPEG_QUALITY = 95

    /** Batas tunggu satu foto, supaya tombolnya tidak terkunci selamanya. */
    const val PHOTO_TIMEOUT_MS = 5_000L

    const val DEFAULT_FPS = 30
    val FPS_CHOICES = listOf(24, 25, DEFAULT_FPS, 60)
    /** Mulai fps ini gambar per detiknya cukup banyak untuk butuh bitrate lebih. */
    const val HIGH_FPS = 60
    const val HIGH_FPS_BITRATE_PERCENT = 150
    const val AUDIO_SAMPLE_RATE = 44_100
    const val AUDIO_BITRATE = 128_000
}
