package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import com.fariq.dualcam.Config

/** Garis bantu yang menunjukkan area video portrait. */
class GuideView(context: Context) : View(context) {
    private val line = Paint().apply {
        color = Color.rgb(255, 193, 7)
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    override fun onDraw(canvas: Canvas) {
        val half = width * Config.PORTRAIT_CROP / 2
        canvas.drawRect(width / 2f - half, 2f, width / 2f + half, height - 2f, line)
    }
}
