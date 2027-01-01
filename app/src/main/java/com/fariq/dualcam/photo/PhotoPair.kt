package com.fariq.dualcam.photo

import com.fariq.dualcam.FramePosition
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.landscapeCrop
import com.fariq.dualcam.portraitCrop
import kotlin.math.roundToInt

private const val FULL_TURN_DEGREES = 360
private const val HALF_TURN_DEGREES = 180
private const val THREE_QUARTER_TURN_DEGREES = 270
private const val QUARTER_TURN_DEGREES = 90

/** Potongan di gambar tersimpan, lalu diputar [rotationDegrees] searah jarum jam supaya tegak. */
data class PhotoRegion(val left: Int, val top: Int, val width: Int, val height: Int, val rotationDegrees: Int)

/**
 * @param stored ukuran gambar sebagaimana tersimpan.
 * @param rotationToNatural derajat searah jarum jam dari gambar tersimpan ke HP berdiri.
 */
fun photoRegion(
    stored: PixelSize,
    rotationToNatural: Int,
    hold: HoldOrientation,
    isPortrait: Boolean,
    position: FramePosition,
): PhotoRegion {
    val isAlongStoredWidth = rotationToNatural % HALF_TURN_DEGREES != 0
    val along = if (isAlongStoredWidth) stored.width else stored.height
    val across = if (isAlongStoredWidth) stored.height else stored.width
    val phone = PixelSize(along, across)
    val crop = if (isPortrait) portraitCrop(phone, hold, position) else landscapeCrop(phone, hold, position)
    // Titik tengah di HP berdiri, dipindahkan ke sumbu gambar tersimpan
    val (centerX, centerY) = when (rotationToNatural % FULL_TURN_DEGREES) {
        QUARTER_TURN_DEGREES -> crop.centerY to 1 - crop.centerX
        HALF_TURN_DEGREES -> 1 - crop.centerX to 1 - crop.centerY
        THREE_QUARTER_TURN_DEGREES -> 1 - crop.centerY to crop.centerX
        else -> crop.centerX to crop.centerY
    }
    val cropAlong = (crop.along * along).roundToInt().coerceAtMost(along)
    val cropAcross = (crop.across * across).roundToInt().coerceAtMost(across)
    val width = if (isAlongStoredWidth) cropAlong else cropAcross
    val height = if (isAlongStoredWidth) cropAcross else cropAlong
    return PhotoRegion(
        left = (centerX * stored.width - width / 2f).roundToInt().coerceIn(0, stored.width - width),
        top = (centerY * stored.height - height / 2f).roundToInt().coerceIn(0, stored.height - height),
        width = width,
        height = height,
        rotationDegrees = (rotationToNatural + FULL_TURN_DEGREES - hold.viewRotationDegrees) % FULL_TURN_DEGREES,
    )
}

/** Ukuran hasil tegak pada piksel asli [source]. */
fun framePhotoSize(source: PixelSize, hold: HoldOrientation, isPortrait: Boolean): PixelSize {
    // Posisi tidak mengubah ukuran
    val position = FramePosition()
    val crop = if (isPortrait) portraitCrop(source, hold, position) else landscapeCrop(source, hold, position)
    val along = (crop.along * source.width).roundToInt()
    val across = (crop.across * source.height).roundToInt()
    return if (hold.isSideways) PixelSize(along, across) else PixelSize(across, along)
}
