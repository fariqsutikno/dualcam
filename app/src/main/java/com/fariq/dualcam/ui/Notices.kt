package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.fariq.dualcam.R

private const val MESSAGE_DURATION_MS = 3_000L
private const val TIME_TEXT_SP = 16f
private const val TEXT_SP = 14f
private const val DOT_SIZE_DP = 10
private const val STANDBY_DOT_SIZE_DP = 6

/** Semua keterangan yang ikut berputar sebagai satu blok: durasi rekam, memori, baterai, siaga, kunci, HP panas, dan pesan. */
class Notices(context: Context) : LinearLayout(context) {
    // Sengaja bukan live region: TalkBack tidak boleh membacakan durasi tiap detik
    private val elapsed = context.pill(TIME_TEXT_SP, RECORD_COLOR)
    private val lowStorage = warningPill()
    private val lowBattery = warningPill()
    private val standby = context.pill(TEXT_SP, PILL_COLOR).apply { setText(R.string.pre_roll_standby) }
    private val lock = context.pill(TEXT_SP, PILL_COLOR).apply {
        setText(R.string.focus_locked)
        setTextColor(ACCENT_COLOR)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val overheating = context.pill(TEXT_SP, PILL_COLOR).apply {
        setText(R.string.overheating)
        setTextColor(ACCENT_COLOR)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val message = context.pill(TEXT_SP, CONTROL_COLOR).apply {
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val queue = ArrayDeque<String>()
    private val nextMessage = Runnable { showNext() }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        elapsed.showDot(Color.WHITE, DOT_SIZE_DP)
        standby.showDot(RECORD_COLOR, STANDBY_DOT_SIZE_DP)
        for (view in listOf<TextView>(elapsed, lowStorage, lowBattery, standby, lock, overheating, message)) {
            view.visibility = View.GONE
            addView(view, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(DOT_SIZE_DP) / 2
            })
        }
    }

    private fun warningPill() = context.pill(TEXT_SP, WARNING_BACKGROUND_COLOR).apply {
        setTextColor(WARNING_TEXT_COLOR)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }

    private fun TextView.showDot(color: Int, sizeDp: Int) {
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setSize(dp(sizeDp), dp(sizeDp))
        }
        setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
        compoundDrawablePadding = dp(sizeDp)
    }

    fun showStandby(isStandingBy: Boolean) {
        standby.visibility = if (isStandingBy) VISIBLE else GONE
    }

    /** null selama masih aman. */
    fun showLowStorage(minutesLeft: Long?) {
        minutesLeft?.let { lowStorage.showText(context.getString(R.string.memory_low, it)) }
        lowStorage.visibility = if (minutesLeft == null) GONE else VISIBLE
    }

    /** null selama masih aman. */
    fun showLowBattery(percent: Int?) {
        percent?.let { lowBattery.showText(context.getString(R.string.battery_low, it)) }
        lowBattery.visibility = if (percent == null) GONE else VISIBLE
    }

    fun showRecording(elapsedText: String, isPaused: Boolean) {
        (elapsed.background as GradientDrawable).setColor(if (isPaused) PAUSED_COLOR else RECORD_COLOR)
        elapsed.showText(elapsedText)
        elapsed.visibility = VISIBLE
    }

    // Dipanggil beberapa kali per detik, sedangkan setText selalu menyusun ulang layar walau isinya sama.
    // setColor dan visibility sudah mengabaikan nilai yang tidak berubah
    private fun TextView.showText(newText: String) {
        if (text.toString() != newText) text = newText
    }

    fun hideRecording() {
        elapsed.visibility = GONE
    }

    fun showLocked(isLocked: Boolean) {
        lock.visibility = if (isLocked) VISIBLE else GONE
    }

    fun showOverheating(isOverheating: Boolean) {
        overheating.visibility = if (isOverheating) VISIBLE else GONE
    }

    /** Antre, supaya penyebab tidak tertimpa hasil simpan. */
    fun show(text: String) {
        queue.addLast(text)
        if (message.visibility != VISIBLE) showNext()
    }

    /** @return pesan yang belum selesai ditampilkan, untuk diteruskan lewat cara lain. */
    fun takePending(): List<String> {
        val shown = message.text.toString().takeIf { message.visibility == VISIBLE }
        val pending = listOfNotNull(shown) + queue
        queue.clear()
        removeCallbacks(nextMessage)
        message.visibility = GONE
        return pending
    }

    private fun showNext() {
        val text = queue.removeFirstOrNull()
        if (text == null) {
            message.visibility = GONE
            return
        }
        message.visibility = VISIBLE
        message.text = text
        postDelayed(nextMessage, MESSAGE_DURATION_MS)
    }
}
