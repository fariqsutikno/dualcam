package com.fariq.dualcam.viewer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.fariq.dualcam.R
import com.fariq.dualcam.storage.Capture
import com.fariq.dualcam.storage.listCaptures
import com.fariq.dualcam.ui.CONTROL_COLOR
import com.fariq.dualcam.ui.DISABLED_ALPHA
import com.fariq.dualcam.ui.PILL_COLOR
import com.fariq.dualcam.ui.TOUCH_TARGET_DP
import com.fariq.dualcam.ui.dp
import com.fariq.dualcam.ui.pill
import com.fariq.dualcam.ui.pillBackground
import java.util.concurrent.Executors

/** Penampil hasil DualCam, menyamping, terbaru dulu. */
class ViewerActivity : ComponentActivity() {
    private val loader = Executors.newSingleThreadExecutor()
    private val captures = mutableListOf<Capture>()
    private val pages = Pages()
    private lateinit var pager: ViewPager2
    private lateinit var emptyText: TextView
    private lateinit var shareButton: Button
    private lateinit var galleryButton: Button
    /** Halaman yang dituju setelah daftar dimuat ulang. */
    private var restoredUri: String? = null
    private var playingPage: CapturePage? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoredUri = savedInstanceState?.getString(SHOWN_URI_KEY)
        setContentView(buildScreen())
    }

    // Hasil baru hanya datang dari layar kamera, dan hapus terjadi di galeri: keduanya lewat onStart
    override fun onStart() {
        super.onStart()
        val appContext = applicationContext
        loader.execute {
            val found = listCaptures(appContext)
            runOnUiThread { if (!isDestroyed) showCaptures(found) }
        }
    }

    override fun onPause() {
        playingPage?.stopVideo()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SHOWN_URI_KEY, shownCapture()?.uri?.toString() ?: restoredUri)
    }

    override fun onDestroy() {
        loader.shutdownNow()
        super.onDestroy()
    }

    private fun shownCapture() = captures.getOrNull(pager.currentItem)

    private fun buildScreen(): View {
        pager = ViewPager2(this).apply {
            adapter = pages
            registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    playingPage?.stopVideo()
                }
            })
        }
        emptyText = pill(MESSAGE_TEXT_SP, PILL_COLOR).apply { visibility = View.GONE }
        shareButton = textButton(R.string.share) { shareShownCapture() }
        galleryButton = textButton(R.string.open_in_gallery) { openShownCaptureInGallery() }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val stage = FrameLayout(this).apply {
            addView(pager, FrameLayout.LayoutParams(match, match))
            addView(emptyText, FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER))
        }
        val buttons = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(GAP_DP), dp(GAP_DP), dp(GAP_DP), dp(GAP_DP))
            for (button in listOf(textButton(R.string.close) { finish() }, shareButton, galleryButton)) {
                addView(button, LinearLayout.LayoutParams(wrap, wrap).apply { marginStart = dp(GAP_DP) })
            }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            addView(stage, LinearLayout.LayoutParams(match, 0, 1f))
            addView(buttons, LinearLayout.LayoutParams(match, wrap))
            setOnApplyWindowInsetsListener { view, insets ->
                view.padForSystemBars(insets)
                insets
            }
        }
    }

    private fun View.padForSystemBars(insets: WindowInsets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            setPadding(bars.left, bars.top, bars.right, bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            setPadding(
                insets.systemWindowInsetLeft,
                maxOf(insets.systemWindowInsetTop, insets.displayCutout?.safeInsetTop ?: 0),
                insets.systemWindowInsetRight,
                insets.systemWindowInsetBottom,
            )
        }
    }

    private fun textButton(labelRes: Int, onClick: () -> Unit) = Button(this).apply {
        setText(labelRes)
        isAllCaps = false
        setTextColor(Color.WHITE)
        stateListAnimator = null
        background = RippleDrawable(ColorStateList.valueOf(Color.GRAY), pillBackground(CONTROL_COLOR), null)
        minHeight = dp(TOUCH_TARGET_DP)
        minimumHeight = dp(TOUCH_TARGET_DP)
        setOnClickListener { onClick() }
    }

    private fun showCaptures(found: List<Capture>?) {
        val wantedUri = shownCapture()?.uri?.toString() ?: restoredUri
        if (found != captures) {
            playingPage?.stopVideo()
            val previousPosition = pager.currentItem
            captures.clear()
            captures.addAll(found.orEmpty())
            pages.notifyDataSetChanged()
            // Hasil yang tadi dilihat bisa sudah dihapus; tetap di sekitar posisi itu
            val position = captures.indexOfFirst { it.uri.toString() == wantedUri }
                .takeIf { it >= 0 } ?: previousPosition.coerceAtMost(captures.lastIndex)
            if (position >= 0) pager.setCurrentItem(position, false)
        }
        emptyText.setText(if (found == null) R.string.captures_unreadable else R.string.no_captures)
        emptyText.visibility = if (captures.isEmpty()) View.VISIBLE else View.GONE
        for (button in listOf(shareButton, galleryButton)) {
            button.isEnabled = captures.isNotEmpty()
            button.alpha = if (button.isEnabled) 1f else DISABLED_ALPHA
        }
    }

    private fun shareShownCapture() {
        val capture = shownCapture() ?: return
        val send = Intent(Intent.ACTION_SEND)
            .setType(capture.mimeType)
            .putExtra(Intent.EXTRA_STREAM, capture.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Tanpa clipData, lembar bagikan tidak mendapat izin baca untuk pratinjau
        send.clipData = ClipData.newRawUri(null, capture.uri)
        startActivity(Intent.createChooser(send, null))
    }

    private fun openShownCaptureInGallery() {
        val capture = shownCapture() ?: return
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(capture.uri, capture.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(view)
        } catch (e: ActivityNotFoundException) {
            Log.w(LOG_TAG, "Tidak ada penampil ${capture.mimeType}", e)
            Toast.makeText(this, R.string.no_viewer_app, Toast.LENGTH_LONG).show()
        }
    }

    private inner class Pages : RecyclerView.Adapter<CapturePage>() {
        override fun getItemCount() = captures.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = CapturePage(parent.context).also { page ->
            page.onPlay = { playingPage = page }
        }

        override fun onBindViewHolder(holder: CapturePage, position: Int) {
            val capture = captures[position]
            val kind = if (capture.isVideo) R.string.video_page else R.string.photo_page
            // Sisi terpanjang layar, supaya tetap tajam setelah HP diputar
            val screenSize = resources.displayMetrics
            holder.show(
                capture,
                getString(kind, position + 1, captures.size),
                loader,
                maxOf(screenSize.widthPixels, screenSize.heightPixels),
            )
        }

        override fun onViewRecycled(holder: CapturePage) = holder.clear()

        override fun onViewDetachedFromWindow(holder: CapturePage) = holder.stopVideo()
    }

    private companion object {
        const val LOG_TAG = "ViewerActivity"
        const val SHOWN_URI_KEY = "shownUri"
        const val GAP_DP = 8
        const val MESSAGE_TEXT_SP = 16f
    }
}
