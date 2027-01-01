package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.widget.FrameLayout
import android.widget.ScrollView
import com.fariq.dualcam.R

private const val CORNER_DP = 20
private const val PADDING_DP = 16

enum class SheetPage(val titleRes: Int) { ADJUST(R.string.adjust), SETTINGS(R.string.settings) }

/** Satu wadah untuk Atur dan Pengaturan; CameraScreen memutarnya utuh mengikuti cara HP dipegang. */
class Sheet(context: Context) : ScrollView(context) {
    val exposurePanel = ExposurePanel(context)
    val settingsPanel = SettingsPanel(context)

    init {
        val corner = context.dp(CORNER_DP).toFloat()
        background = GradientDrawable().apply {
            setColor(CONTROL_COLOR)
            // Hanya sudut atas; ikut berputar, jadi selalu atas menurut pengguna
            cornerRadii = floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f)
        }
        clipToOutline = true
        // Ketukan di sela kontrol tidak boleh tembus ke preview
        isClickable = true
        val pages = FrameLayout(context).apply {
            val padding = context.dp(PADDING_DP)
            setPadding(padding, padding, padding, padding)
            addView(exposurePanel)
            addView(settingsPanel)
        }
        addView(pages)
        visibility = GONE
    }

    /** null menutup lembar. */
    fun show(page: SheetPage?) {
        visibility = if (page == null) GONE else VISIBLE
        if (page == null) return
        exposurePanel.visibility = if (page == SheetPage.ADJUST) VISIBLE else GONE
        settingsPanel.visibility = if (page == SheetPage.SETTINGS) VISIBLE else GONE
        accessibilityPaneTitle = context.getString(page.titleRes)
    }
}
