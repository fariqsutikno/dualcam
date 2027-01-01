package com.fariq.dualcam

import kotlin.math.abs

private const val FRAME_ASPECT = 16f / 9f
private const val SOURCE_CENTRE = 0.5f

/** Ukuran sumber kamera selalu width >= height; sisi panjangnya sepanjang badan HP. */
data class PixelSize(val width: Int, val height: Int)

/**
 * Geseran tiap area, -1..1 di sumbu fisik HP berdiri (0 = tengah): area memanjang ke kanan,
 * area melintang ke bawah.
 */
data class FramePosition(val lengthwise: Float = 0f, val crosswise: Float = 0f)

/**
 * Bagian sumber yang dipakai (1 = penuh), di sumbu pendek dan panjang HP. Titik tengahnya pecahan
 * dari sumber di sumbu HP berdiri, x ke kanan dan y ke bawah.
 */
data class Crop(
    val across: Float,
    val along: Float,
    val centerX: Float = SOURCE_CENTRE,
    val centerY: Float = SOURCE_CENTRE,
)

/** [fallback] dipakai kalau encoder menolak ukuran ini. */
data class VideoSize(val pixels: PixelSize, val bitrate: Int, val fallback: VideoSize? = null)

/** Area 16:9 yang sisi panjangnya sepanjang badan HP. */
fun lengthwiseCrop(source: PixelSize, position: FramePosition): Crop {
    val length = minOf(source.width.toFloat(), source.height * FRAME_ASPECT)
    val across = length / FRAME_ASPECT / source.height
    return Crop(across, along = length / source.width, centerX = shiftedCentre(position.lengthwise, across))
}

/** Area 16:9 selebar HP. */
fun crosswiseCrop(source: PixelSize, position: FramePosition): Crop {
    val along = source.height / FRAME_ASPECT / source.width
    return Crop(across = 1f, along = along, centerY = shiftedCentre(position.crosswise, along))
}

private fun shiftedCentre(position: Float, extent: Float) = SOURCE_CENTRE + position * (1 - extent) / 2

fun landscapeCrop(source: PixelSize, hold: HoldOrientation, position: FramePosition) =
    if (hold.isSideways) lengthwiseCrop(source, position) else crosswiseCrop(source, position)

fun portraitCrop(source: PixelSize, hold: HoldOrientation, position: FramePosition) =
    if (hold.isSideways) crosswiseCrop(source, position) else lengthwiseCrop(source, position)

/**
 * Posisi setelah jari bergeser [dragPx] dari [start]; area mengikuti jari 1:1. Geser mendatar
 * milik area memanjang, geser tegak milik area melintang.
 *
 * @param viewSize ukuran preview di layar, berdiri sepanjang badan HP.
 */
fun dragFrames(
    start: FramePosition,
    isHorizontal: Boolean,
    dragPx: Float,
    source: PixelSize,
    viewSize: PixelSize,
    snapDistancePx: Float,
): FramePosition {
    fun dragged(position: Float, extent: Float, viewPx: Int): Float {
        val roomPx = (1 - extent) * viewPx / 2
        val offsetPx = position * roomPx + dragPx
        // Ruang sesempit jarak tempel dianggap tidak ada, supaya tidak membagi dengan nol
        if (roomPx <= snapDistancePx || abs(offsetPx) <= snapDistancePx) return 0f
        return (offsetPx / roomPx).coerceIn(-1f, 1f)
    }
    return if (isHorizontal) {
        start.copy(lengthwise = dragged(start.lengthwise, lengthwiseCrop(source, start).across, viewSize.width))
    } else {
        start.copy(crosswise = dragged(start.crosswise, crosswiseCrop(source, start).along, viewSize.height))
    }
}

fun videoSize(source: PixelSize, isPortrait: Boolean, hold: HoldOrientation, fps: Int): VideoSize {
    fun size(longSide: Int, shortSide: Int, bitrate: Int, fallback: VideoSize? = null) = VideoSize(
        if (isPortrait) PixelSize(shortSide, longSide) else PixelSize(longSide, shortSide),
        if (fps >= Config.HIGH_FPS) bitrate / 100 * Config.HIGH_FPS_BITRATE_PERCENT else bitrate,
        fallback,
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
fun recordingBitrate(source: PixelSize, hold: HoldOrientation, fps: Int): Int =
    videoSize(source, isPortrait = false, hold, fps).bitrate +
        videoSize(source, isPortrait = true, hold, fps).bitrate +
        2 * Config.AUDIO_BITRATE
