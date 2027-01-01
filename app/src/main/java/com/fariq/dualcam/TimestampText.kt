package com.fariq.dualcam

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

private const val SHADOW_BLUR_PER_TEXT_SIZE = 0.12f
private const val SHADOW_OFFSET_PER_TEXT_SIZE = 0.06f

/** Gaya tulisan waktu yang sama untuk foto dan video. */
fun timestampPaint(layout: TimestampLayout) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    textSize = layout.textSizePx
    typeface = Typeface.DEFAULT_BOLD
    val offsetPx = layout.textSizePx * SHADOW_OFFSET_PER_TEXT_SIZE
    setShadowLayer(layout.textSizePx * SHADOW_BLUR_PER_TEXT_SIZE, offsetPx, offsetPx, Color.BLACK)
}

/** Menulis di kiri bawah [canvas] seukuran [output]. */
fun Canvas.drawTimestamp(text: String, output: PixelSize) {
    val layout = timestampLayout(output)
    drawText(text, layout.marginPx, height - layout.marginPx, timestampPaint(layout))
}
