package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import com.fariq.dualcam.R

private const val RECORDING_DOT_SIZE_PX = 24
private const val STATUS_PADDING_PX = 24
private const val STATUS_BACKGROUND_ALPHA = 160

/** Tampilan: preview 16:9, garis bantu, status rekam, tombol rekam dan cek HP. */
class CameraScreen(context: Context) : FrameLayout(context) {
    val preview = SurfaceView(context)
    val recordButton = Button(context).apply { setText(R.string.record) }
    val reportButton = Button(context).apply { setText(R.string.check_device) }
    // Sengaja bukan live region: TalkBack tidak boleh membacakan durasi tiap detik
    val recordingStatus = TextView(context).apply {
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.argb(STATUS_BACKGROUND_ALPHA, 0, 0, 0))
        setPadding(STATUS_PADDING_PX, STATUS_PADDING_PX, STATUS_PADDING_PX, STATUS_PADDING_PX)
        // Titik digambar, bukan karakter, supaya tidak ikut dibacakan
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.RED)
            setSize(RECORDING_DOT_SIZE_PX, RECORDING_DOT_SIZE_PX)
        }
        setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
        compoundDrawablePadding = STATUS_PADDING_PX
        visibility = View.GONE
    }
    private val guide = GuideView(context)

    init {
        setBackgroundColor(Color.BLACK)
        addView(preview, LayoutParams(0, 0, Gravity.CENTER))
        addView(guide, LayoutParams(0, 0, Gravity.CENTER))
        // Kiri atas: paling jauh dari garis bantu portrait di tengah
        addView(recordingStatus, LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.TOP,
        ).apply {
            marginStart = 48
            topMargin = 48
        })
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
