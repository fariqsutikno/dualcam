package com.fariq.dualcam.camera

import com.fariq.dualcam.Config
import com.fariq.dualcam.PixelSize
import kotlin.math.abs

private const val NANOS_PER_SECOND = 1_000_000_000L
// Kelonggaran untuk kamera yang melaporkan 29,97 fps
private const val MAX_FRAME_DURATION_NS = NANOS_PER_SECOND * 1_001 / (Config.FPS * 1_000)
private const val SHARP_MIN_SHORT_SIDE = 1920
private val MAX_STREAM = PixelSize(3840, 2160)
private val FALLBACK_STREAM = PixelSize(1920, 1080)
private const val MAX_PHOTO_PIXELS = 16_000_000L
// Sensor sering melaporkan JPEG yang sedikit meleset, misalnya 4080x3072 untuk 4:3
private const val RATIO_TOLERANCE = 0.01f
private val ALLOWED_STREAM_RATIOS = listOf(4f / 3f, 16f / 9f)

/** minFrameDurationNs bernilai 0 berarti kamera tidak memberi tahu. */
data class StreamSize(val size: PixelSize, val minFrameDurationNs: Long)

/** Satu kombinasi sesi kamera; [photo] null berarti tanpa aliran foto besar. */
data class SessionSizes(val stream: PixelSize, val photo: PixelSize?)

/** Ukuran sumber dalam urutan percobaan. */
fun rankStreamSizes(available: List<StreamSize>): List<PixelSize> {
    val usable = available
        .filter { it.minFrameDurationNs <= MAX_FRAME_DURATION_NS }
        .map { it.size }
        .filter { size -> ALLOWED_STREAM_RATIOS.any { hasRatio(size, it) } }
        .sortedBy(::countPixels)
    val sharp = usable.filter {
        it.height >= SHARP_MIN_SHORT_SIDE && it.width <= MAX_STREAM.width && it.height <= MAX_STREAM.height
    }
    val smaller = usable.lastOrNull { countPixels(it) < countPixels(FALLBACK_STREAM) }
    return sharp + listOfNotNull(FALLBACK_STREAM.takeIf { it in usable }, smaller)
}

fun choosePhotoSize(available: List<PixelSize>, stream: PixelSize): PixelSize? = available
    .filter { hasRatio(it, stream.width.toFloat() / stream.height) && countPixels(it) <= MAX_PHOTO_PIXELS }
    .maxByOrNull(::countPixels)

fun rankSessions(streams: List<StreamSize>, jpegSizes: List<PixelSize>): List<SessionSizes> {
    val ranked = rankStreamSizes(streams)
    val withPhoto = ranked.mapNotNull { stream ->
        choosePhotoSize(jpegSizes, stream)?.let { SessionSizes(stream, it) }
    }
    return withPhoto + ranked.map { SessionSizes(it, null) }
}

private fun countPixels(size: PixelSize) = size.width.toLong() * size.height

private fun hasRatio(size: PixelSize, ratio: Float) =
    abs(size.width.toFloat() / size.height / ratio - 1f) <= RATIO_TOLERANCE
