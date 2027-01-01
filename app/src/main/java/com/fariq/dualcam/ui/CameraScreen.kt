package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.R

private const val RECORDING_DOT_SIZE_PX = 24
private const val STATUS_PADDING_PX = 24
private const val STATUS_BACKGROUND_ALPHA = 160
private const val CONTROL_MARGIN_PX = 48
// Cukup jauh dari tepi atas supaya status tidak terpotong saat diputar
private const val STATUS_TOP_MARGIN_PX = 144
private const val PREVIEW_BUFFER_WIDTH_PX = 720
// Rasio sebelum kamera melaporkan ukurannya
private val DEFAULT_SOURCE = PixelSize(4, 3)

/** Tampilan: preview seluruh sumber, garis bantu, status rekam, tombol rekam, foto, dan cek HP. */
class CameraScreen(context: Context) : FrameLayout(context) {
    val preview = SurfaceView(context)
    val recordButton = Button(context).apply { setText(R.string.record) }
    val photoButton = Button(context).apply { setText(R.string.take_photo) }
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
    private var source = DEFAULT_SOURCE

    init {
        setBackgroundColor(Color.BLACK)
        addView(preview, LayoutParams(0, 0, Gravity.CENTER))
        addView(guide, LayoutParams(0, 0, Gravity.CENTER))
        addView(recordingStatus, LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP,
        ).apply { topMargin = STATUS_TOP_MARGIN_PX })
        val shutters = LinearLayout(context).apply {
            addView(recordButton)
            addView(photoButton)
        }
        addView(shutters, LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM,
        ).apply { bottomMargin = CONTROL_MARGIN_PX })
        addView(reportButton, LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP,
        ).apply {
            marginEnd = CONTROL_MARGIN_PX
            topMargin = CONTROL_MARGIN_PX
        })
        showSource(DEFAULT_SOURCE)
    }

    /** Preview mengikuti rasio sumber kamera, berdiri sepanjang badan HP. */
    fun showSource(size: PixelSize) {
        source = size
        guide.source = size
        preview.holder.setFixedSize(PREVIEW_BUFFER_WIDTH_PX, PREVIEW_BUFFER_WIDTH_PX * size.width / size.height)
        requestLayout()
    }

    /** Layar tidak disusun ulang; hanya tulisannya yang berputar. */
    fun showHold(hold: HoldOrientation) {
        guide.hold = hold
        for (view in listOf<View>(recordButton, photoButton, reportButton, recordingStatus)) {
            view.rotation = hold.viewRotationDegrees.toFloat()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val previewWidth = minOf(width, height * source.height / source.width)
        for (view in listOf<View>(preview, guide)) {
            view.layoutParams.width = previewWidth
            view.layoutParams.height = previewWidth * source.width / source.height
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
