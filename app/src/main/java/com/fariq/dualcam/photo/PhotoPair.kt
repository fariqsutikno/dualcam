package com.fariq.dualcam.photo

import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.landscapeCrop
import com.fariq.dualcam.portraitCrop
import kotlin.math.roundToInt

private const val FULL_TURN_DEGREES = 360
private const val HALF_TURN_DEGREES = 180

/** Potongan di gambar tersimpan, lalu diputar [rotationDegrees] searah jarum jam supaya tegak. */
data class PhotoRegion(val left: Int, val top: Int, val width: Int, val height: Int, val rotationDegrees: Int)

/**
 * @param stored ukuran gambar sebagaimana tersimpan.
 * @param rotationToNatural derajat searah jarum jam dari gambar tersimpan ke HP berdiri.
 */
fun photoRegion(stored: PixelSize, rotationToNatural: Int, hold: HoldOrientation, isPortrait: Boolean): PhotoRegion {
    val isAlongStoredWidth = rotationToNatural % HALF_TURN_DEGREES != 0
    val along = if (isAlongStoredWidth) stored.width else stored.height
    val across = if (isAlongStoredWidth) stored.height else stored.width
    val phone = PixelSize(along, across)
    val crop = if (isPortrait) portraitCrop(phone, hold) else landscapeCrop(phone, hold)
    val cropAlong = (crop.along * along).roundToInt().coerceAtMost(along)
    val cropAcross = (crop.across * across).roundToInt().coerceAtMost(across)
    val width = if (isAlongStoredWidth) cropAlong else cropAcross
    val height = if (isAlongStoredWidth) cropAcross else cropAlong
    return PhotoRegion(
        left = (stored.width - width) / 2,
        top = (stored.height - height) / 2,
        width = width,
        height = height,
        rotationDegrees = (rotationToNatural + FULL_TURN_DEGREES - hold.viewRotationDegrees) % FULL_TURN_DEGREES,
    )
}

/** Ukuran hasil tegak pada piksel asli [source]. */
fun framePhotoSize(source: PixelSize, hold: HoldOrientation, isPortrait: Boolean): PixelSize {
    val crop = if (isPortrait) portraitCrop(source, hold) else landscapeCrop(source, hold)
    val along = (crop.along * source.width).roundToInt()
    val across = (crop.across * source.height).roundToInt()
    return if (hold.isSideways) PixelSize(along, across) else PixelSize(across, along)
}
