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
import com.fariq.dualcam.settings.ShootMode

private const val TOP_ROW_DP = 64
private const val STATUS_ROW_DP = 32
private const val MODE_ROW_DP = 48
private const val MODE_WIDTH_DP = 72
private const val BOTTOM_ROW_DP = 104
private const val BIG_SHUTTER_SIZE_DP = 80
private const val SMALL_SHUTTER_SIZE_DP = 60
// Tombol bawah ada di tengah tiga kolom sama lebar
private const val BOTTOM_COLUMNS = 3
private const val LEFT_COLUMN = 0
private const val CENTER_COLUMN = 1
private const val RIGHT_COLUMN = 2
private const val THUMBNAIL_SIZE_DP = 52
private const val THUMBNAIL_CORNER_DP = 12
private const val GAP_DP = 12
// Jalur label panduan di tepi; keterangan tidak boleh menimpanya
private const val LABEL_BAND_DP = 40
private const val SHEET_MAX_WIDTH_DP = 420
private const val NOTICE_MAX_WIDTH_DP = 320
private const val COUNTDOWN_TEXT_SP = 112f
private const val BLINK_DURATION_MS = 250L
private const val PREVIEW_BUFFER_WIDTH_PX = 720
// Rasio sebelum kamera melaporkan ukurannya
private val DEFAULT_SOURCE = PixelSize(4, 3)

/**
 * Tata letak tetap mengikuti badan HP: baris atas, status, preview, zoom, mode, dan tombol rana.
 * Saat HP diputar hanya isinya yang berputar; lembar berputar utuh.
 */
class CameraScreen(context: Context) : ViewGroup(context) {
    val preview = SurfaceView(context)
    val guide = GuideView(context)
    val flashButton = RoundButton(context, R.drawable.ic_flash)
    val timerButton = RoundButton(context, R.drawable.ic_timer)
    val adjustButton = RoundButton(context, R.drawable.ic_atur)
    val settingsButton = RoundButton(context, R.drawable.ic_settings)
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
    val statusBar = StatusBar(context)
    val modes = Segments(
        context, ShootMode.entries,
        { context.getString(if (it == ShootMode.PHOTO) R.string.mode_photo else R.string.mode_video) },
        isFilled = false,
    ).apply {
        // Tulisan yang diputar boleh keluar dari selnya
        clipChildren = false
        for (button in buttons.values) {
            button.minWidth = dp(MODE_WIDTH_DP)
            button.setShadowLayer(dp(GAP_DP) / 2f, 0f, 0f, Color.BLACK)
        }
    }
    val sheet = Sheet(context)
    /** Ketukan di luar lembar; ada di bawah semua tombol supaya STOP tidak pernah tertahan. */
    val sheetScrim = View(context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = View.GONE
    }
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
    private val topRow = row(flashButton, timerButton, adjustButton, settingsButton)
    private var isPhotoPrimary = false
    private var isShutterRowKept = false

    private var source = DEFAULT_SOURCE
    private var hold = HoldOrientation.UPRIGHT
    private val safeArea = Rect()
    // Tempat keterangan boleh menempel, di antara baris tombol
    private val noticeRegion = Rect()

    init {
        setBackgroundColor(Color.BLACK)
        // Status dan mode yang diputar boleh keluar sedikit dari barisnya
        clipChildren = false
        // Gambar kecil dan jeda berbagi tempat; hanya salah satunya yang terlihat
        for (view in listOf(preview, blinkCover, guide, sheetScrim, statusBar, zoomPill, modes, topRow, thumbnail,
            pauseButton, recordButton, photoButton, sheet, countdownText, notices)) {
            addView(view)
        }
        showSource(DEFAULT_SOURCE)
    }

    // Satu sel sama lebar per tombol
    private fun row(vararg buttons: View) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        for (button in buttons) {
            val cell = FrameLayout(context)
            cell.addView(button, FrameLayout.LayoutParams(dp(TOUCH_TARGET_DP), dp(TOUCH_TARGET_DP), Gravity.CENTER))
            addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
    }

    /** Selama merekam STOP selalu di tengah, mode disembunyikan, dan lembar tidak menutupi tombol rana. */
    fun showShutters(mode: ShootMode, isRecording: Boolean) {
        modes.show(mode)
        modes.visibility = if (isRecording) View.INVISIBLE else View.VISIBLE
        val isPhotoBig = mode == ShootMode.PHOTO && !isRecording
        if (isPhotoBig == isPhotoPrimary && isRecording == isShutterRowKept) return
        isPhotoPrimary = isPhotoBig
        isShutterRowKept = isRecording
        requestLayout()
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
        for (view in listOf(flashButton, timerButton, adjustButton, settingsButton, thumbnail, pauseButton,
            recordButton, photoButton, countdownText) + statusBar.rotatingViews + modes.buttons.values) {
            view.turnTo(degrees)
        }
        notices.turnTo(degrees)
        sheet.turnTo(degrees)
        // Ukuran lembar ikut berubah saat melintang
        requestLayout()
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
        sheetScrim.measureExactly(width, height)
        topRow.measureExactly(safeWidth, dp(TOP_ROW_DP))
        statusBar.measureExactly(safeWidth, dp(STATUS_ROW_DP))
        for (view in listOf(thumbnail, pauseButton)) view.measureExactly(dp(THUMBNAIL_SIZE_DP), dp(THUMBNAIL_SIZE_DP))
        val recordSize = dp(if (isPhotoPrimary) SMALL_SHUTTER_SIZE_DP else BIG_SHUTTER_SIZE_DP)
        val photoSize = dp(if (isPhotoPrimary) BIG_SHUTTER_SIZE_DP else SMALL_SHUTTER_SIZE_DP)
        recordButton.measureExactly(recordSize, recordSize)
        photoButton.measureExactly(photoSize, photoSize)
        val wrap = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        zoomPill.measure(wrap, wrap)
        countdownText.measure(wrap, wrap)
        modes.measure(wrap, MeasureSpec.makeMeasureSpec(dp(MODE_ROW_DP), MeasureSpec.EXACTLY))
        // Lembar diukur menurut pengguna: saat melintang lebarnya memanjang di badan HP
        val sheetSpace = sheetRegion(safeWidth, safeHeight)
        val along = if (hold.isSideways) sheetSpace.width() else sheetSpace.height()
        val across = if (hold.isSideways) sheetSpace.height() else sheetSpace.width()
        sheet.measure(
            MeasureSpec.makeMeasureSpec(minOf(across, dp(SHEET_MAX_WIDTH_DP)), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(along, MeasureSpec.AT_MOST),
        )
        // Dibatasi supaya tetap muat setelah diputar 90 derajat
        notices.measure(
            MeasureSpec.makeMeasureSpec(minOf(safeWidth - 2 * dp(LABEL_BAND_DP), dp(NOTICE_MAX_WIDTH_DP)), MeasureSpec.AT_MOST),
            wrap,
        )
    }

    /** Tempat lembar, relatif ke sudut kiri atas wilayah aman. Baris atas tetap bisa ditekan. */
    private fun sheetRegion(safeWidth: Int, safeHeight: Int) = Rect(
        0, dp(TOP_ROW_DP), safeWidth, safeHeight - if (isShutterRowKept) dp(BOTTOM_ROW_DP) else 0,
    )

    private fun View.measureExactly(width: Int, height: Int) = measure(
        MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
    )

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val safe = Rect(safeArea.left, safeArea.top, right - left - safeArea.right, bottom - top - safeArea.bottom)
        val headerHeight = dp(TOP_ROW_DP) + dp(STATUS_ROW_DP)
        val rowsHeight = headerHeight + dp(MODE_ROW_DP) + dp(BOTTOM_ROW_DP)
        val spare = safe.height() - rowsHeight - preview.measuredHeight
        // Layar pendek atau sumber tinggi: baris tombol menimpa tepi preview
        val previewTop = if (spare >= 0) {
            safe.top + headerHeight + spare / 2
        } else {
            safe.top + (safe.height() - preview.measuredHeight) / 2
        }
        val previewBottom = previewTop + preview.measuredHeight
        for (view in listOf(preview, guide, blinkCover)) view.placeCentered(safe.centerX(), previewTop)

        sheetScrim.layout(0, 0, sheetScrim.measuredWidth, sheetScrim.measuredHeight)
        topRow.placeCentered(safe.centerX(), safe.top)
        statusBar.placeCentered(safe.centerX(), topRow.bottom)
        val bottomRowTop = safe.bottom - dp(BOTTOM_ROW_DP)
        val bottomCenterY = bottomRowTop + dp(BOTTOM_ROW_DP) / 2
        fun placeInColumn(view: View, column: Int) = view.placeCentered(
            safe.left + safe.width() * (2 * column + 1) / (2 * BOTTOM_COLUMNS),
            bottomCenterY - view.measuredHeight / 2,
        )
        placeInColumn(thumbnail, LEFT_COLUMN)
        placeInColumn(pauseButton, LEFT_COLUMN)
        placeInColumn(recordButton, if (isPhotoPrimary) RIGHT_COLUMN else CENTER_COLUMN)
        placeInColumn(photoButton, if (isPhotoPrimary) CENTER_COLUMN else RIGHT_COLUMN)
        val modeRowTop = bottomRowTop - dp(MODE_ROW_DP)
        modes.placeCentered(safe.centerX(), modeRowTop)

        val floatingBottom = minOf(previewBottom, modeRowTop) - dp(GAP_DP)
        zoomPill.placeCentered(safe.centerX(), floatingBottom - zoomPill.measuredHeight)
        placeSheet(safe)
        countdownText.placeCentered(safe.centerX(), safe.centerY() - countdownText.measuredHeight / 2)

        noticeRegion.set(safe.left, maxOf(previewTop, statusBar.bottom), safe.right, zoomPill.top)
        noticeRegion.inset(dp(LABEL_BAND_DP), 0)
        noticeRegion.top += dp(LABEL_BAND_DP)
        noticeRegion.bottom -= dp(LABEL_BAND_DP)
        notices.placeCentered(noticeRegion.centerX(), noticeRegion.centerY() - notices.measuredHeight / 2)
        val (x, y) = noticeOffset()
        notices.translationX = x
        notices.translationY = y

        guide.setCovered(
            top = (statusBar.bottom - previewTop).coerceAtLeast(0),
            bottom = (previewBottom - zoomPill.top).coerceAtLeast(0),
        )
    }

    // Menempel di tepi bawah menurut pengguna, berputar pada pusatnya sendiri
    private fun placeSheet(safe: Rect) {
        val region = sheetRegion(safe.width(), safe.height()).apply { offset(safe.left, safe.top) }
        val along = if (hold.isSideways) region.width() else region.height()
        val shift = (along - sheet.measuredHeight) / 2
        val (downX, downY) = userDown()
        sheet.placeCentered(
            region.centerX() + downX * shift,
            region.centerY() + downY * shift - sheet.measuredHeight / 2,
        )
    }

    /** Arah "bawah" menurut pengguna di koordinat layar. */
    private fun userDown() = when (hold) {
        HoldOrientation.UPRIGHT -> 0 to 1
        HoldOrientation.TOP_LEFT -> -1 to 0
        HoldOrientation.UPSIDE_DOWN -> 0 to -1
        HoldOrientation.TOP_RIGHT -> 1 to 0
    }

    private fun View.placeCentered(centerX: Int, top: Int) {
        val left = centerX - measuredWidth / 2
        layout(left, top, left + measuredWidth, top + measuredHeight)
    }

    /** Geseran dari tengah wilayah ke tepi atas menurut pengguna. Tinggi blok selalu searah "atas" itu. */
    private fun noticeOffset(): Pair<Float, Float> {
        val halfBlock = notices.measuredHeight / 2f + dp(GAP_DP) / 2
        val (downX, downY) = userDown()
        return -downX * (noticeRegion.width() / 2f - halfBlock) to -downY * (noticeRegion.height() / 2f - halfBlock)
    }
}
