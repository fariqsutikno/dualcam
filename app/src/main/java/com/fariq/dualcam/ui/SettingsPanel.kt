package com.fariq.dualcam.ui

import android.content.Context
import android.widget.LinearLayout
import com.fariq.dualcam.Config
import com.fariq.dualcam.R
import com.fariq.dualcam.camera.FpsChoice

fun Context.describeFps(choice: FpsChoice): String =
    choice.fixedFps?.let { getString(R.string.fps_choice, it) } ?: getString(R.string.fps_auto)

/** Isi lembar "Pengaturan": yang jarang diubah. Disembunyikan selama merekam. */
class SettingsPanel(context: Context) : LinearLayout(context) {
    val fps = Segments(
        context,
        listOf(FpsChoice.AUTO) + Config.FPS_CHOICES.map(::FpsChoice),
        { it.fixedFps?.toString() ?: context.getString(R.string.value_auto) },
    )
    /** true berarti Hemat. */
    val quality = Segments(context, listOf(false, true), {
        context.getString(if (it) R.string.economy else R.string.value_auto)
    })
    val preRollSwitch = context.switchRow(R.string.pre_roll, R.string.pre_roll_hint)
    val gridSwitch = context.switchRow(R.string.grid)
    val timestampSwitch = context.switchRow(R.string.timestamp)
    val watermarkRow = context.linkRow(R.string.watermark).apply { showChevron() }
    val reportRow = context.linkRow(R.string.check_device).apply { showChevron() }

    fun showWatermark(text: String) {
        val shown = text.ifEmpty { context.getString(R.string.watermark_off) }
        watermarkRow.text = context.labelWithHint(R.string.watermark, shown)
    }

    init {
        orientation = VERTICAL
        for ((choice, button) in fps.buttons) button.contentDescription = context.describeFps(choice)
        val rows = listOf(
            context.sheetTitle(R.string.settings),
            context.labeledRow(R.string.adjust_fps, fps),
            context.labeledRow(R.string.quality, quality),
            preRollSwitch, gridSwitch, timestampSwitch, watermarkRow, reportRow,
        )
        for (row in rows) addView(row, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }
}
