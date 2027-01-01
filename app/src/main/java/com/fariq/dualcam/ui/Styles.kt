package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.TextView
import kotlin.math.roundToInt

val ACCENT_COLOR = Color.rgb(0xFF, 0xD6, 0x0A)
val RECORD_COLOR = Color.rgb(0xFF, 0x3B, 0x30)
val PAUSED_COLOR = Color.rgb(0x63, 0x63, 0x66)
val CONTROL_COLOR = Color.rgb(0x1C, 0x1C, 0x1E)
val PANEL_COLOR = Color.argb(0xDB, 0x11, 0x11, 0x13)
val PILL_COLOR = Color.argb(0x99, 0, 0, 0)
const val TOUCH_TARGET_DP = 48
const val DISABLED_ALPHA = 0.4f

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

fun View.dp(value: Int): Int = context.dp(value)

/** Sudut membulat penuh. */
fun Context.pillBackground(color: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(TOUCH_TARGET_DP / 2).toFloat()
}

fun Context.boldText(sizeSp: Float) = TextView(this).apply {
    setTextColor(Color.WHITE)
    textSize = sizeSp
    typeface = Typeface.DEFAULT_BOLD
    gravity = Gravity.CENTER
}

fun Context.pill(sizeSp: Float, color: Int) = boldText(sizeSp).apply {
    background = pillBackground(color)
    setPadding(dp(14), dp(6), dp(14), dp(6))
}
