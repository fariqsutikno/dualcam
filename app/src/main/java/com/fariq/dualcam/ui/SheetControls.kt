package com.fariq.dualcam.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.StateListDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import com.fariq.dualcam.R

private const val TITLE_TEXT_SP = 16f
private const val ROW_TEXT_SP = 14f
private const val SEGMENT_TEXT_SP = 13f
private const val SEGMENT_PADDING_DP = 6
private const val HINT_TEXT_SCALE = 0.8f
private val HINT_COLOR = Color.rgb(0xA1, 0xA1, 0xA6)
private val SWITCH_OFF_COLOR = Color.rgb(0x8E, 0x8E, 0x93)

private val CHECKED = intArrayOf(android.R.attr.state_checked)
private val UNCHECKED = intArrayOf()

private fun checkedColors(checked: Int, unchecked: Int) =
    ColorStateList(arrayOf(CHECKED, UNCHECKED), intArrayOf(checked, unchecked))

/**
 * Satu pilihan dari beberapa; keadaan terpilihnya dibaca TalkBack seperti tombol radio.
 * [isFilled] mengisi latar yang terpilih, selain itu hanya tulisannya yang berwarna.
 */
class Segments<T>(
    context: Context,
    choices: List<T>,
    describe: (T) -> CharSequence,
    isFilled: Boolean = true,
) : RadioGroup(context) {
    var onPicked: (T) -> Unit = {}
    val buttons: Map<T, RadioButton>

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        buttons = choices.associateWith { choice ->
            RadioButton(context).apply {
                id = View.generateViewId()
                buttonDrawable = null
                text = describe(choice)
                textSize = SEGMENT_TEXT_SP
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                minWidth = dp(TOUCH_TARGET_DP)
                minimumWidth = dp(TOUCH_TARGET_DP)
                setPadding(dp(SEGMENT_PADDING_DP), 0, dp(SEGMENT_PADDING_DP), 0)
                setTextColor(checkedColors(if (isFilled) Color.BLACK else ACCENT_COLOR, Color.WHITE))
                background = if (isFilled) {
                    StateListDrawable().apply { addState(CHECKED, context.pillBackground(ACCENT_COLOR)) }
                } else {
                    null
                }
                setOnClickListener { onPicked(choice) }
            }.also { addView(it, LayoutParams(LayoutParams.WRAP_CONTENT, dp(TOUCH_TARGET_DP))) }
        }
    }

    fun show(chosen: T?, offered: Collection<T> = buttons.keys) {
        for ((choice, button) in buttons) button.visibility = if (choice in offered) VISIBLE else GONE
        val chosenButton = chosen?.let(buttons::get)
        if (chosenButton == null) clearCheck() else check(chosenButton.id)
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else DISABLED_ALPHA
        for (index in 0 until childCount) getChildAt(index).isEnabled = enabled
    }
}

fun Context.sheetTitle(textRes: Int? = null) = boldText(TITLE_TEXT_SP).apply {
    textRes?.let(::setText)
    gravity = Gravity.CENTER_VERTICAL
    isAccessibilityHeading = true
}

/** Label dengan baris penjelasan kecil di bawahnya. */
fun Context.labelWithHint(labelRes: Int, hint: CharSequence?): CharSequence {
    val text = SpannableStringBuilder(getString(labelRes))
    if (hint == null) return text
    val start = text.length
    text.append('\n').append(hint)
    for (span in listOf(RelativeSizeSpan(HINT_TEXT_SCALE), ForegroundColorSpan(HINT_COLOR))) {
        text.setSpan(span, start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return text
}

/** Baris bersakelar; seluruh barisnya bisa diketuk. */
// SwitchCompat butuh AppCompat, yang tidak dipakai aplikasi ini
@SuppressLint("UseSwitchCompatOrMaterialCode")
fun Context.switchRow(labelRes: Int, hintRes: Int? = null) = Switch(this).apply {
    text = labelWithHint(labelRes, hintRes?.let(::getString))
    textSize = ROW_TEXT_SP
    setTextColor(Color.WHITE)
    minHeight = dp(TOUCH_TARGET_DP)
    thumbTintList = checkedColors(ACCENT_COLOR, Color.WHITE)
    trackTintList = checkedColors(ACCENT_COLOR, SWITCH_OFF_COLOR)
}

/** Baris yang membuka sesuatu. */
fun Context.linkRow(labelRes: Int) = boldText(ROW_TEXT_SP).apply {
    setText(labelRes)
    gravity = Gravity.CENTER_VERTICAL
    minHeight = dp(TOUCH_TARGET_DP)
    isClickable = true
    isFocusable = true
}

fun TextView.showChevron() {
    setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_chevron, 0)
}

/** Baris berlabel dengan pilihan di sisi kanannya. */
fun Context.labeledRow(labelRes: Int, control: View) = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    val label = boldText(ROW_TEXT_SP).apply {
        setText(labelRes)
        gravity = Gravity.CENTER_VERTICAL
    }
    addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    addView(control)
}
