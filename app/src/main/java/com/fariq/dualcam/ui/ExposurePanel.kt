package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.fariq.dualcam.Config
import com.fariq.dualcam.R
import com.fariq.dualcam.camera.FpsChoice
import com.fariq.dualcam.camera.WhiteBalance

private const val VALUE_TEXT_SP = 16f
private const val LINK_TEXT_SP = 13f
private const val CORNER_DP = 24
// Cukup tinggi untuk tulisan yang diputar 90 derajat
private const val TEXT_ROW_DP = 72
private const val TEXT_CELL_DP = 96
// Empat sel harus muat di HP selebar 360 dp
private const val PRE_ROLL_WIDTH_DP = 72
// Enam pilihan pas di panel pada HP selebar 360 dp
private const val ADJUSTMENT_CHIP_DP = 56
private const val VALUE_CHIP_DP = 64

/** Hal yang bisa diatur lewat penggaris atau deretan pilihan di bawahnya. */
enum class Adjustment(val labelRes: Int) {
    EV(R.string.adjust_ev),
    ISO(R.string.adjust_iso),
    SHUTTER(R.string.adjust_shutter),
    WHITE_BALANCE(R.string.adjust_white_balance),
    FPS(R.string.adjust_fps),
}

private val WHITE_BALANCE_LABELS = mapOf(
    WhiteBalance.AUTO to R.string.white_balance_auto,
    WhiteBalance.SUNNY to R.string.white_balance_sunny,
    WhiteBalance.CLOUDY to R.string.white_balance_cloudy,
    WhiteBalance.SHADE to R.string.white_balance_shade,
    WhiteBalance.INCANDESCENT to R.string.white_balance_incandescent,
    WhiteBalance.FLUORESCENT to R.string.white_balance_fluorescent,
)

fun Context.describeFps(choice: FpsChoice): String =
    choice.fixedFps?.let { getString(R.string.fps_choice, it) } ?: getString(R.string.fps_auto)

/** Strip "Atur": nilai, tautan Tengahkan dan Cek HP, pilihan pengaturan, dan penggaris. */
class ExposurePanel(context: Context) : LinearLayout(context) {
    val ruler = StepRuler(context)
    val centerButton = link(R.string.center_frames)
    val reportButton = link(R.string.check_device)
    val preRollButton = link(R.string.pre_roll)
    val timestampButton = link(R.string.timestamp)
    val economyButton = link(R.string.economy)
    private val rulerValue = context.boldText(VALUE_TEXT_SP).apply {
        setTextColor(ACCENT_COLOR)
        // Pembaca layar sudah mendapat nilainya dari penggaris
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    var onAdjustmentPicked: (Adjustment) -> Unit = {}
    var onWhiteBalancePicked: (WhiteBalance) -> Unit = {}
    private val adjustmentChips = Adjustment.entries.associateWith { adjustment ->
        link(adjustment.labelRes).apply { setOnClickListener { onAdjustmentPicked(adjustment) } }
    }
    val trainButton = link(R.string.train_mode)
    private val whiteBalanceChips = WhiteBalance.entries.associateWith { choice ->
        link(WHITE_BALANCE_LABELS.getValue(choice)).apply { setOnClickListener { onWhiteBalancePicked(choice) } }
    }
    var onFpsPicked: (FpsChoice) -> Unit = {}
    private val fpsChips = (listOf(FpsChoice.AUTO) + Config.FPS_CHOICES.map(::FpsChoice)).associateWith { choice ->
        link(R.string.value_auto).apply {
            choice.fixedFps?.let { text = it.toString() }
            setOnClickListener { onFpsPicked(choice) }
        }
    }
    // Deretan sendiri: baris atas sudah penuh di HP selebar 360 dp
    private val toggleRow = chipRow(listOf(timestampButton, economyButton), VALUE_CHIP_DP)
    private val adjustmentRow = chipRow(adjustmentChips.values + trainButton, ADJUSTMENT_CHIP_DP)
    private val whiteBalanceRow = chipRow(whiteBalanceChips.values, VALUE_CHIP_DP)
    private val fpsRow = chipRow(fpsChips.values, VALUE_CHIP_DP)

    /** Isinya ikut berputar mengikuti cara HP dipegang. */
    val rotatingViews: List<View> = listOf(rulerValue, centerButton, preRollButton, reportButton, trainButton) +
        timestampButton + economyButton + adjustmentChips.values + whiteBalanceChips.values + fpsChips.values

    init {
        orientation = VERTICAL
        background = GradientDrawable().apply {
            setColor(PANEL_COLOR)
            cornerRadius = dp(CORNER_DP).toFloat()
        }
        // Ketukan di sela kontrol tidak boleh tembus ke fokus preview
        isClickable = true
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER }
        for (view in listOf(rulerValue, centerButton, preRollButton, reportButton)) {
            val widthDp = if (view === preRollButton) PRE_ROLL_WIDTH_DP else TEXT_CELL_DP
            row.addView(FrameLayout(context).apply {
                addView(view, FrameLayout.LayoutParams(dp(widthDp), dp(TOUCH_TARGET_DP), Gravity.CENTER))
            }, LayoutParams(0, dp(TEXT_ROW_DP), 1f))
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(toggleRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(adjustmentRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(whiteBalanceRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(fpsRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(ruler, LayoutParams(LayoutParams.MATCH_PARENT, dp(TOUCH_TARGET_DP)))
    }

    private fun link(textRes: Int) = context.boldText(LINK_TEXT_SP).apply {
        setText(textRes)
        setTextColor(ACCENT_COLOR)
        isClickable = true
        isFocusable = true
    }

    // Bisa digeser kalau pilihannya tidak muat, misalnya dengan huruf besar
    private fun chipRow(chips: Collection<TextView>, sizeDp: Int) = HorizontalScrollView(context).apply {
        isFillViewport = true
        isHorizontalScrollBarEnabled = false
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER }
        for (chip in chips) {
            row.addView(FrameLayout(context).apply {
                addView(chip, FrameLayout.LayoutParams(dp(sizeDp), dp(TOUCH_TARGET_DP), Gravity.CENTER))
            }, LayoutParams(dp(sizeDp), dp(sizeDp)))
        }
        addView(row)
    }

    // Terisi saat dipilih, jadi tidak hanya dibedakan lewat warna tulisan
    private fun TextView.showSelected(isSelected: Boolean, restingColor: Int = ACCENT_COLOR) {
        background = if (isSelected) context.pillBackground(ACCENT_COLOR) else null
        setTextColor(if (isSelected) Color.BLACK else restingColor)
    }

    fun showPreRoll(isOn: Boolean) {
        preRollButton.showSelected(isOn)
        preRollButton.contentDescription = context.getString(if (isOn) R.string.pre_roll_on else R.string.pre_roll_off)
    }

    fun showTimestamp(isOn: Boolean) {
        timestampButton.showSelected(isOn)
        timestampButton.contentDescription =
            context.getString(if (isOn) R.string.timestamp_on else R.string.timestamp_off)
    }

    fun showEconomy(isOn: Boolean) {
        economyButton.showSelected(isOn)
        economyButton.contentDescription =
            context.getString(if (isOn) R.string.economy_on else R.string.economy_off)
    }

    fun showToggles(areShown: Boolean) {
        toggleRow.visibility = if (areShown) VISIBLE else GONE
    }

    /** [trainMode] null berarti HP tidak menawarkannya. */
    fun showAdjustments(offered: List<Adjustment>, chosen: Adjustment?, trainMode: Boolean?) {
        for ((adjustment, chip) in adjustmentChips) {
            chip.showCell(adjustment in offered)
            chip.showSelected(adjustment == chosen, Color.WHITE)
            val name = context.getString(
                if (adjustment == Adjustment.WHITE_BALANCE) R.string.white_balance else adjustment.labelRes,
            )
            chip.contentDescription =
                if (adjustment == chosen) context.getString(R.string.adjust_chosen, name) else name
        }
        trainButton.showCell(trainMode != null)
        trainButton.showSelected(trainMode == true, Color.WHITE)
        trainButton.contentDescription =
            context.getString(if (trainMode == true) R.string.train_mode_on else R.string.train_mode_off)
        adjustmentRow.visibility = if (offered.isEmpty() && trainMode == null) GONE else VISIBLE
    }

    /** [chosen] null menyembunyikan deretannya. */
    fun showWhiteBalances(offered: List<WhiteBalance>, chosen: WhiteBalance?) {
        whiteBalanceRow.visibility = if (chosen == null) GONE else VISIBLE
        for ((choice, chip) in whiteBalanceChips) {
            chip.showCell(choice in offered)
            chip.showSelected(choice == chosen, Color.WHITE)
            chip.contentDescription = context.getString(
                if (choice == chosen) R.string.white_balance_chosen else R.string.white_balance_choice,
                context.getString(WHITE_BALANCE_LABELS.getValue(choice)).replace('\n', ' '),
            )
        }
    }

    /** [chosen] null menyembunyikan deretannya. */
    fun showFpsChoices(offered: List<FpsChoice>, chosen: FpsChoice?) {
        fpsRow.visibility = if (chosen == null) GONE else VISIBLE
        for ((choice, chip) in fpsChips) {
            chip.showCell(choice in offered)
            chip.showSelected(choice == chosen, Color.WHITE)
            val name = context.describeFps(choice)
            chip.contentDescription =
                if (choice == chosen) context.getString(R.string.adjust_chosen, name) else name
        }
    }

    // Sel pembungkusnya yang disembunyikan, supaya tidak menyisakan celah
    private fun View.showCell(isShown: Boolean) {
        (parent as View).visibility = if (isShown) VISIBLE else GONE
    }

    fun showCanCenter(canCenter: Boolean) {
        centerButton.showCell(canCenter)
    }

    /** null menyembunyikan nilai dan penggarisnya. */
    fun showRulerValue(text: String?) {
        rulerValue.text = text
        rulerValue.showCell(text != null)
        ruler.visibility = if (text != null) VISIBLE else GONE
    }
}
