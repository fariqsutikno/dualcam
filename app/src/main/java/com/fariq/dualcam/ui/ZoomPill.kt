package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.fariq.dualcam.R

private const val CHIP_TEXT_SP = 13f
private const val CHIP_INSET_DP = 8

/** Pil pilihan zoom; tombol terpilih menampilkan rasio sekarang. */
class ZoomPill(context: Context) : LinearLayout(context) {
    var onZoomPicked: (Float) -> Unit = {}
    private var choices = emptyList<Float>()
    private var ratio = 1f
    private var degrees = 0

    val hasChoices get() = choices.isNotEmpty()

    init {
        background = context.pillBackground(PILL_COLOR)
    }

    fun showRange(range: ClosedFloatingPointRange<Float>) {
        choices = zoomChoices(range)
        removeAllViews()
        for (choice in choices) {
            val chip = context.boldText(CHIP_TEXT_SP)
            chip.rotation = degrees.toFloat()
            chip.setOnClickListener { onZoomPicked(choice) }
            addView(chip, LayoutParams(dp(TOUCH_TARGET_DP), dp(TOUCH_TARGET_DP)))
        }
        showRatio(ratio)
    }

    fun showRatio(newRatio: Float) {
        ratio = newRatio
        val chosen = chosenZoomIndex(choices, ratio)
        choices.forEachIndexed { index, choice ->
            val chip = getChildAt(index) as TextView
            val isChosen = index == chosen
            chip.text = if (isChosen) formatZoom(ratio) + "×" else formatZoom(choice)
            chip.setTextColor(if (isChosen) ACCENT_COLOR else Color.WHITE)
            chip.background = if (isChosen) InsetDrawable(chosenCircle(), dp(CHIP_INSET_DP)) else null
            chip.contentDescription = context.getString(
                if (isChosen) R.string.zoom_chosen else R.string.zoom_choice,
                formatZoom(if (isChosen) ratio else choice),
            )
        }
    }

    fun turnChips(newDegrees: Int) {
        degrees = newDegrees
        for (index in 0 until childCount) getChildAt(index).turnTo(degrees)
    }

    private fun chosenCircle() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(PILL_COLOR)
    }
}
