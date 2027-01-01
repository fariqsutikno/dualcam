package com.fariq.dualcam

private const val FRAME_ASPECT = 16f / 9f

/** Ukuran sumber kamera selalu width >= height; sisi panjangnya sepanjang badan HP. */
data class PixelSize(val width: Int, val height: Int)

/** Bagian tengah sumber yang dipakai (1 = penuh), di sumbu pendek dan panjang HP. */
data class CenterCrop(val across: Float, val along: Float)

/** [fallback] dipakai kalau encoder menolak ukuran ini. */
data class VideoSize(val pixels: PixelSize, val bitrate: Int, val fallback: VideoSize? = null)

/** Area 16:9 yang sisi panjangnya sepanjang badan HP. */
fun lengthwiseCrop(source: PixelSize): CenterCrop {
    val length = minOf(source.width.toFloat(), source.height * FRAME_ASPECT)
    return CenterCrop(across = length / FRAME_ASPECT / source.height, along = length / source.width)
}

/** Area 16:9 selebar HP. */
fun crosswiseCrop(source: PixelSize) =
    CenterCrop(across = 1f, along = source.height / FRAME_ASPECT / source.width)

fun landscapeCrop(source: PixelSize, hold: HoldOrientation) =
    if (hold.isSideways) lengthwiseCrop(source) else crosswiseCrop(source)

fun portraitCrop(source: PixelSize, hold: HoldOrientation) =
    if (hold.isSideways) crosswiseCrop(source) else lengthwiseCrop(source)

fun videoSize(source: PixelSize, isPortrait: Boolean, hold: HoldOrientation): VideoSize {
    fun size(longSide: Int, shortSide: Int, bitrate: Int, fallback: VideoSize? = null) = VideoSize(
        if (isPortrait) PixelSize(shortSide, longSide) else PixelSize(longSide, shortSide), bitrate, fallback,
    )
    if (isPortrait != hold.isSideways) {
        return size(Config.VIDEO_LONG_SIDE, Config.VIDEO_SHORT_SIDE, Config.LENGTHWISE_BITRATE)
    }
    val compact = size(Config.COMPACT_LONG_SIDE, Config.COMPACT_SHORT_SIDE, Config.COMPACT_BITRATE)
    // Sumber yang sempit tidak punya cukup piksel melintang untuk 1080p
    if (source.height < Config.VIDEO_LONG_SIDE) return compact
    return size(Config.VIDEO_LONG_SIDE, Config.VIDEO_SHORT_SIDE, Config.CROSSWISE_BITRATE, compact)
}

/** Semua track di kedua file; audio ditulis ke masing-masing file. */
fun recordingBitrate(source: PixelSize, hold: HoldOrientation): Int =
    videoSize(source, isPortrait = false, hold).bitrate +
        videoSize(source, isPortrait = true, hold).bitrate +
        2 * Config.AUDIO_BITRATE
