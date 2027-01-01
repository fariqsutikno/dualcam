package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.R

private const val TOP_ROW_DP = 64
private const val BOTTOM_ROW_DP = 104
private const val RECORD_SIZE_DP = 80
private const val PHOTO_SIZE_DP = 60
private const val THUMBNAIL_SIZE_DP = 52
private const val THUMBNAIL_CORNER_DP = 12
private const val GAP_DP = 12
// Jalur label panduan di tepi; keterangan tidak boleh menimpanya
private const val LABEL_BAND_DP = 40
private const val PANEL_MAX_WIDTH_DP = 360
private const val NOTICE_MAX_WIDTH_DP = 320
private const val COUNTDOWN_TEXT_SP = 112f
private const val BLINK_DURATION_MS = 250L
private const val PREVIEW_BUFFER_WIDTH_PX = 720
// Rasio sebelum kamera melaporkan ukurannya
private val DEFAULT_SOURCE = PixelSize(4, 3)

/**
 * Tata letak tetap mengikuti badan HP: baris atas, preview, zoom, dan tombol rana.
 * Saat HP diputar hanya isinya yang berputar.
 */
class CameraScreen(context: Context) : ViewGroup(context) {
    val preview = SurfaceView(context)
    val guide = GuideView(context)
    val flashButton = RoundButton(context, R.drawable.ic_flash)
    val timerButton = RoundButton(context, R.drawable.ic_timer)
    val gridButton = RoundButton(context, R.drawable.ic_grid)
    val adjustButton = RoundButton(context, R.drawable.ic_atur)
    val recordButton = ShutterButton(context, isRecord = true)
    val photoButton = ShutterButton(context, isRecord = false)
    val thumbnail = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = context.pillBackground(CONTROL_COLOR).apply { cornerRadius = dp(THUMBNAIL_CORNER_DP).toFloat() }
        clipToOutline = true
        contentDescription = context.getString(R.string.open_last_capture)
        isFocusable = true
        visibility = View.INVISIBLE
    }
    val pauseButton = RoundButton(context, R.drawable.ic_pause).apply { visibility = View.INVISIBLE }
    val zoomPill = ZoomPill(context)
    val exposurePanel = ExposurePanel(context)
    val notices = Notices(context)
    val countdownText = context.boldText(COUNTDOWN_TEXT_SP).apply {
        setShadowLayer(dp(GAP_DP).toFloat(), 0f, 0f, Color.BLACK)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        visibility = View.GONE
    }
    private val blinkCover = View(context).apply {
        setBackgroundColor(Color.BLACK)
        alpha = 0f
    }
    private val topRow = row(flashButton to TOUCH_TARGET_DP, timerButton to TOUCH_TARGET_DP,
        gridButton to TOUCH_TARGET_DP, adjustButton to TOUCH_TARGET_DP)
    private val bottomRow = row(thumbnail to THUMBNAIL_SIZE_DP, recordButton to RECORD_SIZE_DP,
        photoButton to PHOTO_SIZE_DP)

    private var source = DEFAULT_SOURCE
    private var hold = HoldOrientation.UPRIGHT
    private val safeArea = Rect()
    // Tempat keterangan boleh menempel, di antara baris tombol
    private val noticeRegion = Rect()

    init {
        setBackgroundColor(Color.BLACK)
        for (view in listOf(preview, blinkCover, guide, topRow, bottomRow, zoomPill, exposurePanel,
            countdownText, notices)) {
            addView(view)
        }
        // Berbagi sel dengan gambar kecil; hanya salah satunya yang terlihat
        (thumbnail.parent as FrameLayout).addView(
            pauseButton, FrameLayout.LayoutParams(dp(THUMBNAIL_SIZE_DP), dp(THUMBNAIL_SIZE_DP), Gravity.CENTER),
        )
        exposurePanel.visibility = View.GONE
        showSource(DEFAULT_SOURCE)
    }

    // Satu sel sama lebar per tombol
    private fun row(vararg cells: Pair<View, Int>) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        for ((view, sizeDp) in cells) {
            val cell = FrameLayout(context)
            cell.addView(view, FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp), Gravity.CENTER))
            addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
    }

    /** Preview mengikuti rasio sumber kamera, berdiri sepanjang badan HP. */
    fun showSource(size: PixelSize) {
        source = size
        guide.source = size
        preview.holder.setFixedSize(PREVIEW_BUFFER_WIDTH_PX, PREVIEW_BUFFER_WIDTH_PX * size.width / size.height)
        requestLayout()
    }

    /** Layar tidak disusun ulang; hanya isinya yang berputar. */
    fun showHold(newHold: HoldOrientation) {
        if (newHold == hold) return
        hold = newHold
        val degrees = hold.viewRotationDegrees
        guide.hold = hold
        zoomPill.turnChips(degrees)
        for (view in listOf(flashButton, timerButton, gridButton, adjustButton, thumbnail, pauseButton, recordButton,
            photoButton, exposurePanel.exposureValue, exposurePanel.centerButton, exposurePanel.reportButton,
            exposurePanel.preRollButton,
            countdownText)) {
            view.turnTo(degrees)
        }
        notices.turnTo(degrees)
        val (x, y) = noticeOffset()
        notices.animate().translationX(x).translationY(y)
    }

    /** Kedip singkat sebagai tanda foto diambil. */
    fun blink() {
        blinkCover.alpha = 1f
        blinkCover.animate().alpha(0f).setDuration(BLINK_DURATION_MS)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            safeArea.set(bars.left, bars.top, bars.right, bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            safeArea.set(
                insets.systemWindowInsetLeft,
                maxOf(insets.systemWindowInsetTop, insets.displayCutout?.safeInsetTop ?: 0),
                insets.systemWindowInsetRight,
                insets.systemWindowInsetBottom,
            )
        }
        requestLayout()
        return insets
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        val safeWidth = width - safeArea.left - safeArea.right
        val safeHeight = height - safeArea.top - safeArea.bottom
        val previewWidth = minOf(safeWidth, safeHeight * source.height / source.width)
        for (view in listOf(preview, guide, blinkCover)) {
            view.measureExactly(previewWidth, previewWidth * source.width / source.height)
        }
        topRow.measureExactly(safeWidth, dp(TOP_ROW_DP))
        bottomRow.measureExactly(safeWidth, dp(BOTTOM_ROW_DP))
        val wrap = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        zoomPill.measure(wrap, wrap)
        countdownText.measure(wrap, wrap)
        exposurePanel.measure(
            MeasureSpec.makeMeasureSpec(minOf(safeWidth - 2 * dp(GAP_DP), dp(PANEL_MAX_WIDTH_DP)), MeasureSpec.EXACTLY),
            wrap,
        )
        // Dibatasi supaya tetap muat setelah diputar 90 derajat
        notices.measure(
            MeasureSpec.makeMeasureSpec(minOf(safeWidth - 2 * dp(LABEL_BAND_DP), dp(NOTICE_MAX_WIDTH_DP)), MeasureSpec.AT_MOST),
            wrap,
        )
    }

    private fun View.measureExactly(width: Int, height: Int) = measure(
        MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
    )

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val safe = Rect(safeArea.left, safeArea.top, right - left - safeArea.right, bottom - top - safeArea.bottom)
        val rowsHeight = dp(TOP_ROW_DP) + dp(BOTTOM_ROW_DP)
        val spare = safe.height() - rowsHeight - preview.measuredHeight
        // Layar pendek atau sumber tinggi: baris tombol menimpa tepi preview
        val previewTop = if (spare >= 0) {
            safe.top + dp(TOP_ROW_DP) + spare / 2
        } else {
            safe.top + (safe.height() - preview.measuredHeight) / 2
        }
        val previewBottom = previewTop + preview.measuredHeight
        for (view in listOf(preview, guide, blinkCover)) view.placeCentered(safe.centerX(), previewTop)

        topRow.placeCentered(safe.centerX(), safe.top)
        val bottomRowTop = safe.bottom - dp(BOTTOM_ROW_DP)
        bottomRow.placeCentered(safe.centerX(), bottomRowTop)

        val floatingBottom = minOf(previewBottom, bottomRowTop) - dp(GAP_DP)
        zoomPill.placeCentered(safe.centerX(), floatingBottom - zoomPill.measuredHeight)
        exposurePanel.placeCentered(safe.centerX(), floatingBottom - exposurePanel.measuredHeight)
        countdownText.placeCentered(safe.centerX(), safe.centerY() - countdownText.measuredHeight / 2)

        val floating = if (exposurePanel.visibility == View.VISIBLE) exposurePanel else zoomPill
        noticeRegion.set(safe.left, maxOf(previewTop, topRow.bottom), safe.right, floating.top)
        noticeRegion.inset(dp(LABEL_BAND_DP), 0)
        noticeRegion.top += dp(LABEL_BAND_DP)
        noticeRegion.bottom -= dp(LABEL_BAND_DP)
        notices.placeCentered(noticeRegion.centerX(), noticeRegion.centerY() - notices.measuredHeight / 2)
        val (x, y) = noticeOffset()
        notices.translationX = x
        notices.translationY = y

        guide.setCovered(
            top = (topRow.bottom - previewTop).coerceAtLeast(0),
            bottom = (previewBottom - zoomPill.top).coerceAtLeast(0),
        )
    }

    private fun View.placeCentered(centerX: Int, top: Int) {
        val left = centerX - measuredWidth / 2
        layout(left, top, left + measuredWidth, top + measuredHeight)
    }

    /** Geseran dari tengah wilayah ke tepi atas menurut pengguna. Tinggi blok selalu searah "atas" itu. */
    private fun noticeOffset(): Pair<Float, Float> {
        val halfBlock = notices.measuredHeight / 2f + dp(GAP_DP) / 2
        val across = noticeRegion.width() / 2f - halfBlock
        val along = noticeRegion.height() / 2f - halfBlock
        return when (hold) {
            HoldOrientation.UPRIGHT -> 0f to -along
            HoldOrientation.TOP_LEFT -> across to 0f
            HoldOrientation.UPSIDE_DOWN -> 0f to along
            HoldOrientation.TOP_RIGHT -> -across to 0f
        }
    }
}
