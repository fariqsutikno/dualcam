package com.fariq.dualcam.ui

import android.content.Context
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.fariq.dualcam.R
import com.fariq.dualcam.camera.WhiteBalance

/** Hal yang bisa diatur lewat penggaris atau deretan pilihan di bawahnya. */
enum class Adjustment(val labelRes: Int) {
    EV(R.string.adjust_ev),
    ISO(R.string.adjust_iso),
    SHUTTER(R.string.adjust_shutter),
    WHITE_BALANCE(R.string.adjust_white_balance),
}

val WHITE_BALANCE_LABELS = mapOf(
    WhiteBalance.AUTO to R.string.value_auto,
    WhiteBalance.SUNNY to R.string.white_balance_sunny,
    WhiteBalance.CLOUDY to R.string.white_balance_cloudy,
    WhiteBalance.SHADE to R.string.white_balance_shade,
    WhiteBalance.INCANDESCENT to R.string.white_balance_incandescent,
    WhiteBalance.FLUORESCENT to R.string.white_balance_fluorescent,
)

/** Isi lembar "Atur": hanya yang mengubah gambar. */
class ExposurePanel(context: Context) : LinearLayout(context) {
    private val title = context.sheetTitle().apply {
        setTextColor(ACCENT_COLOR)
        // Pembaca layar sudah mendapat nilainya dari penggaris atau pilihannya
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    val autoButton = context.linkRow(R.string.value_auto).apply {
        setTextColor(ACCENT_COLOR)
        minWidth = dp(TOUCH_TARGET_DP)
    }
    val adjustments = Segments(context, Adjustment.entries, { context.getString(it.labelRes) })
    val whiteBalances =
        Segments(context, WhiteBalance.entries, { context.getString(WHITE_BALANCE_LABELS.getValue(it)) })
    val ruler = StepRuler(context)
    val trainSwitch = context.switchRow(R.string.train_mode, R.string.train_mode_hint)
    val centerRow = context.linkRow(R.string.center_frames)
    private val header = LinearLayout(context).apply {
        addView(title, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(autoButton)
    }
    private val whiteBalanceScroll = HorizontalScrollView(context).apply {
        isFillViewport = true
        isHorizontalScrollBarEnabled = false
        addView(whiteBalances)
    }

    init {
        orientation = VERTICAL
        adjustments.buttons.getValue(Adjustment.WHITE_BALANCE).contentDescription =
            context.getString(R.string.white_balance)
        for (view in listOf(header, adjustments, whiteBalanceScroll)) addView(view, MATCH_WIDTH, WRAP)
        addView(ruler, MATCH_WIDTH, context.dp(TOUCH_TARGET_DP))
        addView(trainSwitch, MATCH_WIDTH, WRAP)
        addView(centerRow, MATCH_WIDTH, WRAP)
    }

    /** [chosen] null berarti HP tidak menawarkan satu pengaturan pun. */
    fun showAdjustments(offered: List<Adjustment>, chosen: Adjustment?) {
        val visibility = if (chosen == null) GONE else VISIBLE
        header.visibility = visibility
        adjustments.visibility = visibility
        adjustments.show(chosen, offered)
        if (chosen == null) ruler.visibility = GONE
    }

    /** [chosen] null menyembunyikan deretannya. */
    fun showWhiteBalances(offered: List<WhiteBalance>, chosen: WhiteBalance?) {
        whiteBalanceScroll.visibility = if (chosen == null) GONE else VISIBLE
        whiteBalances.show(chosen, offered)
    }

    fun showValue(text: String, hasRuler: Boolean) {
        title.text = text
        ruler.visibility = if (hasRuler) VISIBLE else GONE
    }

    /** null berarti HP tidak menawarkan Mode Kereta. */
    fun showTrainMode(isOn: Boolean?) {
        trainSwitch.visibility = if (isOn == null) GONE else VISIBLE
        trainSwitch.isChecked = isOn == true
    }

    fun showCanCenter(canCenter: Boolean) {
        centerRow.visibility = if (canCenter) VISIBLE else GONE
    }

    private companion object {
        const val MATCH_WIDTH = LayoutParams.MATCH_PARENT
        const val WRAP = LayoutParams.WRAP_CONTENT
    }
}
