package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import com.fariq.dualcam.CenterCrop
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.R
import com.fariq.dualcam.crosswiseCrop
import com.fariq.dualcam.lengthwiseCrop

private val EDGE_COLOR = Color.argb(0xA6, 255, 255, 255)
private val SCRIM_COLOR = Color.argb(0x60, 0, 0, 0)
private val GRID_COLOR = Color.argb(0x66, 255, 255, 255)
private const val BRACKET_LENGTH_DP = 22
private const val BRACKET_WIDTH_DP = 3
private const val FOCUS_SIZE_DP = 72
private const val LABEL_SIZE_SP = 12f
private const val LABEL_HEIGHT_EM = 2f
private const val LABEL_PADDING_EM = 0.8f
private const val LABEL_MARGIN_DP = 8
private const val BRIEF_FOCUS_MS = 1_200L

/** Garis bantu kedua area video, label, grid, dan kotak fokus di atas preview. */
class GuideView(context: Context) : View(context) {
    var source = PixelSize(4, 3)
        set(value) {
            field = value
            invalidate()
        }
    var hold = HoldOrientation.UPRIGHT
        set(value) {
            field = value
            invalidate()
        }
    var isGridOn = false
        set(value) {
            field = value
            invalidate()
        }
    var areLabelsShown = true
        set(value) {
            field = value
            invalidate()
        }
    // Bagian atas dan bawah preview yang tertutup tombol
    private var coveredTop = 0
    private var coveredBottom = 0
    private var focusPoint: PointF? = null
    private val hideFocusSquare = Runnable { hideFocus() }

    private val edge = stroke(EDGE_COLOR, dp(1))
    private val bracket = stroke(ACCENT_COLOR, dp(BRACKET_WIDTH_DP)).apply { strokeCap = Paint.Cap.ROUND }
    private val gridLine = stroke(GRID_COLOR, dp(1))
    private val labelBackground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PILL_COLOR }
    private val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL_SIZE_SP, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private fun stroke(strokeColor: Int, widthPx: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        style = Paint.Style.STROKE
        strokeWidth = widthPx.toFloat()
    }

    fun setCovered(top: Int, bottom: Int) {
        coveredTop = top
        coveredBottom = bottom
        invalidate()
    }

    /** [x] dan [y] 0..1. Kotak yang tidak [isHeld] hilang sendiri. */
    fun showFocus(x: Float, y: Float, isHeld: Boolean) {
        removeCallbacks(hideFocusSquare)
        focusPoint = PointF(x, y)
        if (!isHeld) postDelayed(hideFocusSquare, BRIEF_FOCUS_MS)
        invalidate()
    }

    fun hideFocus() {
        removeCallbacks(hideFocusSquare)
        focusPoint = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val lengthwise = areaOf(lengthwiseCrop(source))
        val crosswise = areaOf(crosswiseCrop(source))
        canvas.save()
        canvas.clipOutRect(lengthwise)
        canvas.clipOutRect(crosswise)
        canvas.drawColor(SCRIM_COLOR)
        canvas.restore()
        canvas.drawRect(lengthwise, edge)
        canvas.drawRect(crosswise, edge)
        if (isGridOn) drawGrid(canvas, lengthwise)
        drawBrackets(canvas, crosswise)
        if (areLabelsShown) drawLabels(canvas, lengthwise, crosswise)
        drawFocus(canvas)
    }

    private fun areaOf(crop: CenterCrop): RectF {
        val halfWidth = width * crop.across / 2
        val halfHeight = height * crop.along / 2
        return RectF(width / 2f - halfWidth, height / 2f - halfHeight, width / 2f + halfWidth, height / 2f + halfHeight)
            .apply { inset(dp(BRACKET_WIDTH_DP) / 2f, dp(BRACKET_WIDTH_DP) / 2f) }
    }

    private fun drawGrid(canvas: Canvas, area: RectF) {
        for (third in 1..2) {
            val x = area.left + area.width() * third / 3
            val y = area.top + area.height() * third / 3
            canvas.drawLine(x, area.top, x, area.bottom, gridLine)
            canvas.drawLine(area.left, y, area.right, y, gridLine)
        }
    }

    private fun drawBrackets(canvas: Canvas, area: RectF) {
        val length = dp(BRACKET_LENGTH_DP).toFloat()
        for ((x, towardX) in listOf(area.left to length, area.right to -length)) {
            for ((y, towardY) in listOf(area.top to length, area.bottom to -length)) {
                canvas.drawLine(x, y, x + towardX, y, bracket)
                canvas.drawLine(x, y, x, y + towardY, bracket)
            }
        }
    }

    // Area fisiknya tetap; hasil mana yang keluar darinya bergantung arah HP
    private fun drawLabels(canvas: Canvas, lengthwise: RectF, crosswise: RectF) {
        val lengthwiseName = if (hold.isSideways) R.string.guide_landscape else R.string.guide_portrait
        val crosswiseName = if (hold.isSideways) R.string.guide_portrait else R.string.guide_landscape
        val pillHeight = labelText.textSize * LABEL_HEIGHT_EM
        val inset = pillHeight / 2 + dp(LABEL_MARGIN_DP)

        // Label area melintang: menempel di tepi atas menurut pengguna, di dalam areanya
        val inner = PointF(crosswise.centerX(), crosswise.centerY())
        when (hold) {
            HoldOrientation.UPRIGHT -> inner.y = crosswise.top + inset
            HoldOrientation.TOP_LEFT -> inner.x = crosswise.right - inset
            HoldOrientation.UPSIDE_DOWN -> inner.y = crosswise.bottom - inset
            HoldOrientation.TOP_RIGHT -> inner.x = crosswise.left + inset
        }
        drawLabel(canvas, crosswiseName, inner, ACCENT_COLOR)

        // Label area memanjang: di luar area melintang, supaya tidak memotong garisnya
        val visibleTop = maxOf(lengthwise.top, coveredTop.toFloat())
        val topBandY = (visibleTop + crosswise.top) / 2
        val outer = when (hold) {
            HoldOrientation.UPRIGHT -> PointF(lengthwise.centerX(), visibleTop + inset)
            HoldOrientation.TOP_LEFT -> PointF(lengthwise.right - inset, topBandY)
            HoldOrientation.UPSIDE_DOWN ->
                PointF(lengthwise.centerX(), minOf(lengthwise.bottom, (height - coveredBottom).toFloat()) - inset)
            HoldOrientation.TOP_RIGHT -> PointF(lengthwise.left + inset, topBandY)
        }
        drawLabel(canvas, lengthwiseName, outer, Color.WHITE)
    }

    private fun drawLabel(canvas: Canvas, name: Int, center: PointF, textColor: Int) {
        val text = context.getString(name).uppercase()
        val halfWidth = labelText.measureText(text) / 2 + labelText.textSize * LABEL_PADDING_EM
        val halfHeight = labelText.textSize * LABEL_HEIGHT_EM / 2
        labelText.color = textColor
        canvas.save()
        canvas.rotate(hold.viewRotationDegrees.toFloat(), center.x, center.y)
        canvas.drawRoundRect(
            center.x - halfWidth, center.y - halfHeight, center.x + halfWidth, center.y + halfHeight,
            halfHeight, halfHeight, labelBackground,
        )
        canvas.drawText(text, center.x, center.y - (labelText.ascent() + labelText.descent()) / 2, labelText)
        canvas.restore()
    }

    private fun drawFocus(canvas: Canvas) {
        val point = focusPoint ?: return
        val half = dp(FOCUS_SIZE_DP) / 2f
        val x = point.x * width
        val y = point.y * height
        canvas.drawRect(x - half, y - half, x + half, y + half, bracket)
    }
}
