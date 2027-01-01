package com.fariq.dualcam.ui

import android.app.AlertDialog
import android.content.Context
import android.text.InputFilter
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import com.fariq.dualcam.MAX_WATERMARK_LENGTH
import com.fariq.dualcam.R
import com.fariq.dualcam.StampCorner

private const val DIALOG_PADDING_DP = 20

private val CORNER_LABELS = mapOf(
    StampCorner.TOP_LEFT to R.string.corner_top_left,
    StampCorner.TOP_RIGHT to R.string.corner_top_right,
    StampCorner.BOTTOM_LEFT to R.string.corner_bottom_left,
    StampCorner.BOTTOM_RIGHT to R.string.corner_bottom_right,
)

/** Satu baris teks dan pojoknya. Teks kosong berarti watermark mati. */
fun showWatermarkDialog(
    context: Context,
    text: String,
    corner: StampCorner,
    onSave: (String, StampCorner) -> Unit,
) {
    val input = EditText(context).apply {
        setText(text)
        hint = context.getString(R.string.watermark_hint, MAX_WATERMARK_LENGTH)
        isSingleLine = true
        filters = arrayOf(InputFilter.LengthFilter(MAX_WATERMARK_LENGTH))
    }
    val buttons = StampCorner.entries.associateWith { choice ->
        RadioButton(context).apply {
            id = View.generateViewId()
            setText(CORNER_LABELS.getValue(choice))
            minHeight = context.dp(TOUCH_TARGET_DP)
        }
    }
    val corners = RadioGroup(context).apply {
        buttons.values.forEach(::addView)
        check(buttons.getValue(corner).id)
    }
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val padding = context.dp(DIALOG_PADDING_DP)
        setPadding(padding, 0, padding, 0)
        addView(input)
        addView(corners)
    }
    AlertDialog.Builder(context)
        .setTitle(R.string.watermark)
        .setView(content)
        .setPositiveButton(R.string.save) { _, _ ->
            val picked = buttons.entries.first { it.value.id == corners.checkedRadioButtonId }.key
            onSave(input.text.toString(), picked)
        }
        .setNegativeButton(R.string.cancel, null)
        .show()
}
