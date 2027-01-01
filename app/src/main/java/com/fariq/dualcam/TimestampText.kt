package com.fariq.dualcam

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

private const val SHADOW_BLUR_PER_TEXT_SIZE = 0.12f
private const val SHADOW_OFFSET_PER_TEXT_SIZE = 0.06f

/** Gaya tulisan yang sama untuk foto dan video. */
fun timestampPaint(layout: TimestampLayout) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    textSize = layout.textSizePx
    typeface = Typeface.DEFAULT_BOLD
    val offsetPx = layout.textSizePx * SHADOW_OFFSET_PER_TEXT_SIZE
    setShadowLayer(layout.textSizePx * SHADOW_BLUR_PER_TEXT_SIZE, offsetPx, offsetPx, Color.BLACK)
}

private fun widestLinePx(lines: List<String>, layout: TimestampLayout): Float {
    val paint = timestampPaint(layout)
    return lines.maxOf(paint::measureText)
}

/** Ukuran huruf untuk [lines] di hasil seukuran [output]. */
fun fittedLayout(lines: List<String>, output: PixelSize): TimestampLayout {
    val base = timestampLayout(output)
    return base.shrunkToFit(widestLinePx(lines, base), output.width)
}

/** Lebar blok tulisan berikut jarak tepinya. */
fun stampWidthPx(lines: List<String>, layout: TimestampLayout): Float =
    widestLinePx(lines, layout) + 2 * layout.marginPx

/** Menulis di pojok [corner] dari kanvas ini: seluruh foto, atau blok seukuran tulisannya. */
fun Canvas.drawStamp(lines: List<String>, corner: StampCorner, layout: TimestampLayout) {
    val paint = timestampPaint(layout)
    if (corner.isRight) paint.textAlign = Paint.Align.RIGHT
    val x = if (corner.isRight) width - layout.marginPx else layout.marginPx
    lines.forEachIndexed { line, text ->
        drawText(text, x, layout.baselinePx(line, lines.size, height, corner), paint)
    }
}
