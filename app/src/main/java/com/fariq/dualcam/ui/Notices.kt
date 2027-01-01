package com.fariq.dualcam.ui

import android.content.Context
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

/** Semua keterangan yang ikut berputar sebagai satu blok: durasi rekam, kunci, dan pesan. */
class Notices(context: Context) : LinearLayout(context) {
    // Sengaja bukan live region: TalkBack tidak boleh membacakan durasi tiap detik
    private val elapsed = context.pill(TIME_TEXT_SP, RECORD_COLOR)
    private val remaining = context.pill(TEXT_SP, PILL_COLOR)
    private val lock = context.pill(TEXT_SP, PILL_COLOR).apply {
        setText(R.string.focus_locked)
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
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(android.graphics.Color.WHITE)
            setSize(dp(DOT_SIZE_DP), dp(DOT_SIZE_DP))
        }
        elapsed.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
        elapsed.compoundDrawablePadding = dp(DOT_SIZE_DP)
        for (view in listOf<TextView>(elapsed, remaining, lock, message)) {
            view.visibility = View.GONE
            addView(view, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(DOT_SIZE_DP) / 2
            })
        }
    }

    fun showRecording(elapsedText: String, remainingText: String, isPaused: Boolean) {
        (elapsed.background as GradientDrawable).setColor(if (isPaused) PAUSED_COLOR else RECORD_COLOR)
        elapsed.showText(elapsedText)
        remaining.showText(remainingText)
        elapsed.visibility = VISIBLE
        remaining.visibility = VISIBLE
    }

    // Dipanggil beberapa kali per detik, sedangkan setText selalu menyusun ulang layar walau isinya sama.
    // setColor dan visibility sudah mengabaikan nilai yang tidak berubah
    private fun TextView.showText(newText: String) {
        if (text.toString() != newText) text = newText
    }

    fun hideRecording() {
        elapsed.visibility = GONE
        remaining.visibility = GONE
    }

    fun showLocked(isLocked: Boolean) {
        lock.visibility = if (isLocked) VISIBLE else GONE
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
