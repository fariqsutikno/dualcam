package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.fariq.dualcam.R

private const val BATTERY_TEXT_SP = 12f
private const val ICON_SIZE_DP = 20
private const val ITEM_GAP_DP = 16

/** Ikon memori dan baterai di bawah baris atas; berputar di tempat. */
class StatusBar(context: Context) : LinearLayout(context) {
    private val memory = ImageView(context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private val battery = context.boldText(BATTERY_TEXT_SP)

    val rotatingViews: List<View> = listOf(memory, battery)

    init {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        // Persen baterai yang diputar lebih tinggi daripada barisnya
        clipChildren = false
        clipToPadding = false
        setPadding(dp(ITEM_GAP_DP), 0, dp(ITEM_GAP_DP), 0)
        addView(memory, LayoutParams(dp(ICON_SIZE_DP), dp(ICON_SIZE_DP)))
        addView(battery, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(ITEM_GAP_DP)
        })
        showMemory(isLow = false)
    }

    fun showMemory(isLow: Boolean) {
        memory.setImageResource(if (isLow) R.drawable.ic_memory_low else R.drawable.ic_memory_ok)
        memory.contentDescription =
            context.getString(if (isLow) R.string.memory_almost_full else R.string.memory_enough)
    }

    fun showBattery(percent: Int, isLow: Boolean) {
        val color = if (isLow) WARNING_TEXT_COLOR else Color.WHITE
        val icon = checkNotNull(context.getDrawable(R.drawable.ic_battery)).mutate()
        icon.setTint(color)
        icon.setBounds(0, 0, dp(ICON_SIZE_DP), dp(ICON_SIZE_DP))
        battery.setCompoundDrawablesRelative(icon, null, null, null)
        battery.setTextColor(color)
        battery.text = context.getString(R.string.percent, percent)
        battery.contentDescription = context.getString(R.string.battery_level, percent)
    }
}
