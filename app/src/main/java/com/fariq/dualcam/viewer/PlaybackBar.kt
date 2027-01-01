package com.fariq.dualcam.viewer

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.VideoView
import com.fariq.dualcam.R
import com.fariq.dualcam.ui.RoundButton
import com.fariq.dualcam.ui.TOUCH_TARGET_DP
import com.fariq.dualcam.ui.boldText
import com.fariq.dualcam.ui.dp
import com.fariq.dualcam.ui.formatDuration

private const val PROGRESS_INTERVAL_MS = 250L
private const val TIME_TEXT_SP = 12f
private const val MS_PER_SECOND = 1000

/**
 * Kontrol putar sebaris. Bukan MediaController bawaan karena jendelanya menutupi tombol lain.
 */
class PlaybackBar(context: Context) : LinearLayout(context) {
    private var video: VideoView? = null
    private val toggle = RoundButton(context, R.drawable.ic_pause).apply { setOnClickListener { togglePause() } }
    private val position = SeekBar(context).apply {
        contentDescription = context.getString(R.string.video_position)
        minimumHeight = dp(TOUCH_TARGET_DP)
    }
    private val time = context.boldText(TIME_TEXT_SP)
    private val tick = object : Runnable {
        override fun run() {
            showProgress()
            postDelayed(this, PROGRESS_INTERVAL_MS)
        }
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.INVISIBLE
        addView(toggle, LayoutParams(dp(TOUCH_TARGET_DP), dp(TOUCH_TARGET_DP)))
        addView(position, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(time)
        position.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progressMs: Int, fromUser: Boolean) {
                if (fromUser) video?.seekTo(progressMs)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit

            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }

    fun control(playing: VideoView?) {
        video = playing
        removeCallbacks(tick)
        visibility = if (playing == null) View.INVISIBLE else View.VISIBLE
        showToggle(isPaused = false)
        if (playing != null) tick.run()
    }

    private fun togglePause() {
        val playing = video ?: return
        // isPlaying masih false selama disiapkan, jadi keadaan tombol yang dipakai
        val isPausing = !toggle.isActive
        if (isPausing) playing.pause() else playing.start()
        showToggle(isPausing)
    }

    private fun showToggle(isPaused: Boolean) {
        toggle.isActive = isPaused
        toggle.showIcon(if (isPaused) R.drawable.ic_play else R.drawable.ic_pause)
        toggle.contentDescription = context.getString(if (isPaused) R.string.play_video else R.string.pause_video)
    }

    private fun showProgress() {
        val playing = video ?: return
        // Durasi -1 selama video belum siap
        val durationMs = playing.duration.coerceAtLeast(0)
        val positionMs = playing.currentPosition.coerceIn(0, durationMs)
        position.max = durationMs
        position.progress = positionMs
        time.text = context.getString(
            R.string.video_time,
            formatDuration((positionMs / MS_PER_SECOND).toLong()),
            formatDuration((durationMs / MS_PER_SECOND).toLong()),
        )
    }
}
