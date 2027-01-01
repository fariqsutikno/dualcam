package com.fariq.dualcam.camera

import com.fariq.dualcam.PixelSize
import kotlin.math.roundToInt

// Sisi kotak ukur dibanding sisi pendek gambar yang terlihat
private const val METERING_SIDE_DIVISOR = 8

/** Kotak di koordinat active array sensor; (0,0) pojok kiri atasnya. */
data class ArrayRect(val left: Int, val top: Int, val width: Int, val height: Int)

/** Bagian tengah sensor untuk zoom lewat crop region. */
fun cropRegion(array: PixelSize, zoomRatio: Float): ArrayRect {
    val width = (array.width / zoomRatio).roundToInt()
    val height = (array.height / zoomRatio).roundToInt()
    return ArrayRect((array.width - width) / 2, (array.height - height) / 2, width, height)
}

/**
 * Kotak ukur untuk titik di preview (0..1, HP berdiri, x ke kanan, y ke bawah). [region] adalah
 * bagian array yang sedang dipakai; sumber [stream] mengambil bagian tengahnya sesuai rasionya.
 */
fun meteringRect(x: Float, y: Float, sensorOrientation: Int, stream: PixelSize, region: ArrayRect): ArrayRect {
    val viewX = x.coerceIn(0f, 1f)
    val viewY = y.coerceIn(0f, 1f)
    // Kebalikan dari putaran sensor ke layar
    val (acrossSensor, downSensor) = when (sensorOrientation) {
        90 -> viewY to 1f - viewX
        180 -> 1f - viewX to 1f - viewY
        270 -> 1f - viewY to viewX
        else -> viewX to viewY
    }
    val streamRatio = stream.width.toFloat() / stream.height
    val visibleWidth = minOf(region.width.toFloat(), region.height * streamRatio)
    val visibleHeight = minOf(region.height.toFloat(), region.width / streamRatio)
    val visibleLeft = region.left + (region.width - visibleWidth) / 2
    val visibleTop = region.top + (region.height - visibleHeight) / 2
    val side = (minOf(visibleWidth, visibleHeight) / METERING_SIDE_DIVISOR).roundToInt()
    fun startAt(position: Float, origin: Float, length: Float) =
        (origin + position * length - side / 2f).coerceIn(origin, origin + length - side).roundToInt()
    return ArrayRect(
        startAt(acrossSensor, visibleLeft, visibleWidth),
        startAt(downSensor, visibleTop, visibleHeight),
        side,
        side,
    )
}
