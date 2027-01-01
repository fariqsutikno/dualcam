package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import com.fariq.dualcam.R

/** Tampilan: preview 16:9, garis bantu, tombol rekam dan cek HP. */
class CameraScreen(context: Context) : FrameLayout(context) {
    val preview = SurfaceView(context)
    val recordButton = Button(context).apply { setText(R.string.record) }
    val reportButton = Button(context).apply { setText(R.string.check_device) }
    private val guide = GuideView(context)

    init {
        setBackgroundColor(Color.BLACK)
        addView(preview, LayoutParams(0, 0, Gravity.CENTER))
        addView(guide, LayoutParams(0, 0, Gravity.CENTER))
        addView(recordButton, LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL,
        ).apply { marginEnd = 48 })
        addView(reportButton, LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP,
        ).apply {
            marginEnd = 48
            topMargin = 48
        })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val previewWidth = minOf(width, height * 16 / 9)
        for (view in listOf<View>(preview, guide)) {
            view.layoutParams.width = previewWidth
            view.layoutParams.height = previewWidth * 9 / 16
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
