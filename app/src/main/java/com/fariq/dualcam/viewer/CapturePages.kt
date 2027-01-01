package com.fariq.dualcam.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.VideoView
import androidx.recyclerview.widget.RecyclerView
import com.fariq.dualcam.R
import com.fariq.dualcam.storage.Capture
import com.fariq.dualcam.ui.PILL_COLOR
import com.fariq.dualcam.ui.RoundButton
import com.fariq.dualcam.ui.TOUCH_TARGET_DP
import com.fariq.dualcam.ui.dp
import com.fariq.dualcam.ui.pill
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future

private const val LOG_TAG = "CapturePages"
private const val PLAY_BUTTON_DP = TOUCH_TARGET_DP + 24
private const val MESSAGE_TEXT_SP = 16f

/** Satu halaman penampil: foto utuh, atau gambar awal video dengan tombol putar. */
class CapturePage(context: Context) : RecyclerView.ViewHolder(FrameLayout(context)) {
    private val root = itemView as FrameLayout
    private val picture = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val playButton = RoundButton(context, R.drawable.ic_play).apply {
        contentDescription = context.getString(R.string.play_video)
    }
    private val failureText: TextView = context.pill(MESSAGE_TEXT_SP, PILL_COLOR).apply {
        setText(R.string.file_unreadable)
    }
    private var capture: Capture? = null
    private var loading: Future<*>? = null
    private var player: VideoView? = null
    /** Video mulai diputar di halaman ini, atau null kalau sudah berhenti. */
    var onVideoChanged: (VideoView?) -> Unit = {}
    var areControlsShown = true
        set(value) {
            field = value
            showPlayButton()
        }

    init {
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        root.layoutParams = ViewGroup.LayoutParams(match, match)
        root.addView(picture, FrameLayout.LayoutParams(match, match))
        val playSize = context.dp(PLAY_BUTTON_DP)
        root.addView(playButton, FrameLayout.LayoutParams(playSize, playSize, Gravity.CENTER))
        root.addView(failureText, FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER))
        playButton.setOnClickListener { play() }
    }

    fun show(shown: Capture, description: String, decoder: ExecutorService, maxSidePx: Int) {
        clear()
        capture = shown
        picture.contentDescription = description
        showPlayButton()
        val context = root.context.applicationContext
        loading = decoder.submit {
            val bitmap = try {
                if (shown.isVideo) loadFirstFrame(context, shown, maxSidePx) else loadPhoto(context, shown, maxSidePx)
            } catch (e: Exception) {
                Log.w(LOG_TAG, "${shown.uri} tidak terbaca", e)
                null
            }
            root.post {
                // Halaman bisa sudah dipakai ulang untuk hasil lain
                if (capture != shown) return@post
                if (bitmap == null) showFailure() else picture.setImageBitmap(bitmap)
            }
        }
    }

    fun clear() {
        stopVideo()
        loading?.cancel(false)
        capture = null
        picture.setImageDrawable(null)
        failureText.visibility = View.GONE
        showPlayButton()
    }

    fun stopVideo() {
        val video = player ?: return
        player = null
        video.stopPlayback()
        root.removeView(video)
        picture.visibility = View.VISIBLE
        showPlayButton()
        onVideoChanged(null)
    }

    private fun showPlayButton() {
        val isOffered = capture?.isVideo == true && player == null && areControlsShown
        playButton.visibility = if (isOffered) View.VISIBLE else View.GONE
    }

    private fun play() {
        val uri = capture?.uri ?: return
        val video = VideoView(root.context)
        player = video
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        root.addView(video, FrameLayout.LayoutParams(match, match, Gravity.CENTER))
        video.contentDescription = picture.contentDescription
        video.setOnPreparedListener {
            picture.visibility = View.INVISIBLE
        }
        video.setOnCompletionListener { stopVideo() }
        video.setOnErrorListener { _, what, extra ->
            Log.w(LOG_TAG, "$uri gagal diputar: $what/$extra")
            stopVideo()
            showFailure()
            true
        }
        showPlayButton()
        failureText.visibility = View.GONE
        video.setVideoURI(uri)
        // Sebelum siap, start() hanya dicatat; jeda sebelum siap tetap berlaku
        video.start()
        onVideoChanged(video)
    }

    private fun showFailure() {
        failureText.visibility = View.VISIBLE
        failureText.announceForAccessibility(failureText.text)
    }
}

private fun loadPhoto(context: Context, capture: Capture, maxSidePx: Int): Bitmap {
    val source = ImageDecoder.createSource(context.contentResolver, capture.uri)
    return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val scale = minOf(1f, maxSidePx.toFloat() / maxOf(info.size.width, info.size.height))
        decoder.setTargetSize(
            (info.size.width * scale).toInt().coerceAtLeast(1),
            (info.size.height * scale).toInt().coerceAtLeast(1),
        )
    }
}

private fun loadFirstFrame(context: Context, capture: Capture, maxSidePx: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, capture.uri)
        retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxSidePx, maxSidePx)
    } finally {
        retriever.release()
    }
}
