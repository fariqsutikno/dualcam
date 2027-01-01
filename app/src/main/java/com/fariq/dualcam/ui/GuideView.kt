package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.fariq.dualcam.CenterCrop
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.R
import com.fariq.dualcam.crosswiseCrop
import com.fariq.dualcam.lengthwiseCrop

private const val LINE_WIDTH_PX = 4f
private const val SCRIM_ALPHA = 140
private const val LABEL_SIZE_PX = 28f
// Jarak pusat label dari tepi areanya; muat untuk label yang diputar maupun tidak
private const val LABEL_INSET_PX = 80f

/** Garis bantu kedua area video di atas preview; di luar keduanya digelapkan. */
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

    private val line = Paint().apply {
        color = Color.rgb(255, 193, 7)
        style = Paint.Style.STROKE
        strokeWidth = LINE_WIDTH_PX
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = LABEL_SIZE_PX
        textAlign = Paint.Align.CENTER
        setShadowLayer(LINE_WIDTH_PX, 0f, 0f, Color.BLACK)
    }

    override fun onDraw(canvas: Canvas) {
        val lengthwise = areaOf(lengthwiseCrop(source))
        val crosswise = areaOf(crosswiseCrop(source))
        canvas.save()
        canvas.clipOutRect(lengthwise)
        canvas.clipOutRect(crosswise)
        canvas.drawColor(Color.argb(SCRIM_ALPHA, 0, 0, 0))
        canvas.restore()
        canvas.drawRect(lengthwise, line)
        canvas.drawRect(crosswise, line)
        // Area fisiknya tetap; hasil mana yang keluar darinya bergantung arah HP
        val lengthwiseName = if (hold.isSideways) R.string.guide_landscape else R.string.guide_portrait
        val crosswiseName = if (hold.isSideways) R.string.guide_portrait else R.string.guide_landscape
        drawLabel(canvas, lengthwiseName, lengthwise.centerX(), lengthwise.top + LABEL_INSET_PX)
        drawLabel(canvas, crosswiseName, crosswise.left + LABEL_INSET_PX, crosswise.centerY())
    }

    private fun areaOf(crop: CenterCrop): RectF {
        val halfWidth = width * crop.across / 2
        val halfHeight = height * crop.along / 2
        return RectF(width / 2f - halfWidth, height / 2f - halfHeight, width / 2f + halfWidth, height / 2f + halfHeight)
            .apply { inset(LINE_WIDTH_PX / 2, LINE_WIDTH_PX / 2) }
    }

    private fun drawLabel(canvas: Canvas, name: Int, x: Float, y: Float) {
        canvas.save()
        canvas.rotate(hold.viewRotationDegrees.toFloat(), x, y)
        canvas.drawText(context.getString(name), x, y, label)
        canvas.restore()
    }
}
