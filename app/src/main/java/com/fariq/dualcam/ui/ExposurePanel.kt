package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.fariq.dualcam.R

private const val VALUE_TEXT_SP = 16f
private const val LINK_TEXT_SP = 13f
private const val CORNER_DP = 24
// Cukup tinggi untuk tulisan yang diputar 90 derajat
private const val TEXT_ROW_DP = 72
private const val TEXT_CELL_DP = 96
// Empat sel harus muat di HP selebar 360 dp
private const val PRE_ROLL_WIDTH_DP = 72

/** Strip "Atur": nilai EV, tautan Tengahkan dan Cek HP, dan penggaris. */
class ExposurePanel(context: Context) : LinearLayout(context) {
    val ruler = ExposureRuler(context)
    val centerButton = link(R.string.center_frames)
    val reportButton = link(R.string.check_device)
    val preRollButton = link(R.string.pre_roll)
    val exposureValue = context.boldText(VALUE_TEXT_SP).apply {
        setTextColor(ACCENT_COLOR)
        // Pembaca layar sudah mendapat nilainya dari penggaris
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        orientation = VERTICAL
        background = GradientDrawable().apply {
            setColor(PANEL_COLOR)
            cornerRadius = dp(CORNER_DP).toFloat()
        }
        // Ketukan di sela kontrol tidak boleh tembus ke fokus preview
        isClickable = true
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER }
        for (view in listOf(exposureValue, centerButton, preRollButton, reportButton)) {
            val widthDp = if (view === preRollButton) PRE_ROLL_WIDTH_DP else TEXT_CELL_DP
            row.addView(FrameLayout(context).apply {
                addView(view, FrameLayout.LayoutParams(dp(widthDp), dp(TOUCH_TARGET_DP), Gravity.CENTER))
            }, LayoutParams(0, dp(TEXT_ROW_DP), 1f))
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(ruler, LayoutParams(LayoutParams.MATCH_PARENT, dp(TOUCH_TARGET_DP)))
    }

    private fun link(textRes: Int) = context.boldText(LINK_TEXT_SP).apply {
        setText(textRes)
        setTextColor(ACCENT_COLOR)
        isClickable = true
        isFocusable = true
    }

    // Terisi saat nyala, jadi tidak hanya dibedakan lewat warna tulisan
    fun showPreRoll(isOn: Boolean) {
        preRollButton.background = if (isOn) context.pillBackground(ACCENT_COLOR) else null
        preRollButton.setTextColor(if (isOn) Color.BLACK else ACCENT_COLOR)
        preRollButton.contentDescription = context.getString(if (isOn) R.string.pre_roll_on else R.string.pre_roll_off)
    }

    fun showCanCenter(canCenter: Boolean) {
        (centerButton.parent as FrameLayout).visibility = if (canCenter) VISIBLE else GONE
    }

    fun showExposureStep() {
        exposureValue.text = context.getString(R.string.exposure_value, formatExposure(ruler.step, ruler.stepEv))
    }

    fun showHasExposure(hasExposure: Boolean) {
        val visibility = if (hasExposure) VISIBLE else GONE
        ruler.visibility = visibility
        (exposureValue.parent as FrameLayout).visibility = visibility
    }
}
