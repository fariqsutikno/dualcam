package com.fariq.dualcam.viewer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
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
import android.widget.RelativeLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.fariq.dualcam.R
import com.fariq.dualcam.storage.Capture
import com.fariq.dualcam.storage.Moment
import com.fariq.dualcam.storage.listMoments
import com.fariq.dualcam.ui.ACCENT_COLOR
import com.fariq.dualcam.ui.PILL_COLOR
import com.fariq.dualcam.ui.RoundButton
import com.fariq.dualcam.ui.TOUCH_TARGET_DP
import com.fariq.dualcam.ui.boldText
import com.fariq.dualcam.ui.dp
import com.fariq.dualcam.ui.pill
import com.fariq.dualcam.ui.pillBackground
import java.util.concurrent.Executors

private const val LOG_TAG = "ViewerActivity"
private const val SHOWN_KEY = "shownMoment"
private const val PORTRAIT_KEY = "isPortraitChosen"
private const val GAP_DP = 4
private const val TITLE_TEXT_SP = 15f
private const val BUTTON_TEXT_SP = 14f
private const val MESSAGE_TEXT_SP = 16f
private const val CONTROLS_CHANGED = "controls"
/** Cukup gelap supaya tulisan abu-abu tetap terbaca di atas gambar yang putih. */
private val SCRIM_COLOR = Color.argb(0xCC, 0, 0, 0)
private val SECONDARY_TEXT_COLOR = Color.rgb(0xA1, 0xA1, 0xA6)
private val SEGMENT_COLOR = Color.rgb(0x3A, 0x3A, 0x3C)

/** Penampil hasil DualCam: satu halaman satu momen, terbaru dulu. */
class ViewerActivity : ComponentActivity() {
    private val pictureLoader = Executors.newSingleThreadExecutor()
    // Terpisah supaya gambar kecil tidak mengantre di belakang foto besar
    private val thumbnailLoader = Executors.newSingleThreadExecutor()
    private val moments = mutableListOf<Moment<Capture>>()
    private val pages = Pages()
    private lateinit var pager: ViewPager2
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var dateText: TextView
    private lateinit var timeText: TextView
    private lateinit var shareButton: View
    private lateinit var galleryButton: Button
    private lateinit var segments: LinearLayout
    private lateinit var landscapeSegment: Button
    private lateinit var portraitSegment: Button
    private lateinit var playbackBar: PlaybackBar
    private lateinit var filmstrip: Filmstrip
    private lateinit var emptyText: TextView
    private var isPortraitChosen = false
    private var areControlsShown = true
    /** Momen yang dituju setelah daftar dimuat ulang. */
    private var restoredKey: String? = null
    private var playingPage: CapturePage? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoredKey = savedInstanceState?.getString(SHOWN_KEY)
        isPortraitChosen = savedInstanceState?.getBoolean(PORTRAIT_KEY) ?: false
        setContentView(buildScreen())
    }

    // Hasil baru hanya datang dari layar kamera, dan hapus terjadi di galeri: keduanya lewat onStart
    override fun onStart() {
        super.onStart()
        val appContext = applicationContext
        pictureLoader.execute {
            val found = listMoments(appContext)
            runOnUiThread { if (!isDestroyed) showMoments(found) }
        }
    }

    override fun onPause() {
        playingPage?.stopVideo()
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        arrangeForOrientation()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SHOWN_KEY, shownMoment()?.key ?: restoredKey)
        outState.putBoolean(PORTRAIT_KEY, isPortraitChosen)
    }

    override fun onDestroy() {
        pictureLoader.shutdownNow()
        thumbnailLoader.shutdownNow()
        super.onDestroy()
    }

    private fun shownMoment() = moments.getOrNull(pager.currentItem)

    private fun shownCapture() = shownMoment()?.version(isPortraitChosen)

    private fun buildScreen(): View {
        pager = ViewPager2(this).apply {
            id = View.generateViewId()
            adapter = pages
            registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                    filmstrip.center(position, positionOffset)
                }

                override fun onPageSelected(position: Int) {
                    playingPage?.stopVideo()
                    showShownMoment()
                }
            })
        }
        topBar = buildTopBar()
        bottomBar = buildBottomBar()
        emptyText = pill(MESSAGE_TEXT_SP, PILL_COLOR).apply { visibility = View.GONE }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val screen = RelativeLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(pager)
            addView(topBar, RelativeLayout.LayoutParams(match, wrap).apply {
                addRule(RelativeLayout.ALIGN_PARENT_TOP)
            })
            addView(bottomBar, RelativeLayout.LayoutParams(match, wrap).apply {
                addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            })
            addView(emptyText, RelativeLayout.LayoutParams(wrap, wrap).apply {
                addRule(RelativeLayout.CENTER_IN_PARENT)
            })
            setOnApplyWindowInsetsListener { view, insets ->
                view.padForSystemBars(insets)
                insets
            }
        }
        arrangeForOrientation()
        showShownMoment()
        return screen
    }

    private fun buildTopBar(): LinearLayout {
        dateText = boldText(TITLE_TEXT_SP)
        timeText = boldText(TITLE_TEXT_SP).apply { setTextColor(SECONDARY_TEXT_COLOR) }
        shareButton = roundButton(R.drawable.ic_share, R.string.share_capture) { shareShownCapture() }
        val title = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(dateText)
            addView(timeText)
        }
        val size = dp(TOUCH_TARGET_DP)
        return LinearLayout(this).apply {
            id = View.generateViewId()
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(SCRIM_COLOR)
            setPadding(dp(GAP_DP), dp(GAP_DP), dp(GAP_DP), dp(GAP_DP))
            addView(roundButton(R.drawable.ic_back, R.string.back) { finish() }, LinearLayout.LayoutParams(size, size))
            addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(shareButton, LinearLayout.LayoutParams(size, size))
        }
    }

    private fun buildBottomBar(): LinearLayout {
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        landscapeSegment = textButton(R.string.guide_landscape) { chooseVersion(isPortrait = false) }
        portraitSegment = textButton(R.string.guide_portrait) { chooseVersion(isPortrait = true) }
        segments = LinearLayout(this).apply {
            background = pillBackground(SEGMENT_COLOR)
            addView(landscapeSegment)
            addView(portraitSegment)
        }
        playbackBar = PlaybackBar(this)
        // Satu tempat untuk keduanya, supaya tinggi bilah (dan gambar di portrait) tidak berubah
        val versionOrPlayback = FrameLayout(this).apply {
            addView(segments, FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER))
            addView(playbackBar, FrameLayout.LayoutParams(match, wrap, Gravity.CENTER))
        }
        filmstrip = Filmstrip(this, thumbnailLoader) { position -> pager.setCurrentItem(position, false) }
        galleryButton = textButton(R.string.open_in_gallery) { openShownCaptureInGallery() }
        return LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(SCRIM_COLOR)
            setPadding(dp(GAP_DP), dp(GAP_DP), dp(GAP_DP), dp(GAP_DP))
            addView(versionOrPlayback, LinearLayout.LayoutParams(match, wrap))
            addView(filmstrip, LinearLayout.LayoutParams(match, wrap))
        }
    }

    /** Portrait: gambar di antara kedua bilah. Menyamping: gambar penuh, bilah di atasnya. */
    private fun arrangeForOrientation() {
        val isSideways = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        pager.layoutParams = RelativeLayout.LayoutParams(match, match).apply {
            if (isSideways) return@apply
            addRule(RelativeLayout.BELOW, topBar.id)
            addRule(RelativeLayout.ABOVE, bottomBar.id)
        }
        // Menyamping layarnya pendek, jadi tombol galeri naik ke bilah atas
        (galleryButton.parent as ViewGroup?)?.removeView(galleryButton)
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val params = LinearLayout.LayoutParams(wrap, wrap)
        if (isSideways) {
            topBar.addView(galleryButton, topBar.indexOfChild(shareButton), params)
        } else {
            bottomBar.addView(galleryButton, params)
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

    private fun roundButton(iconRes: Int, descriptionRes: Int, onClick: () -> Unit) =
        RoundButton(this, iconRes).apply {
            contentDescription = getString(descriptionRes)
            setOnClickListener { onClick() }
        }

    private fun textButton(labelRes: Int, onClick: () -> Unit) = Button(this).apply {
        setText(labelRes)
        isAllCaps = false
        textSize = BUTTON_TEXT_SP
        setTextColor(Color.WHITE)
        stateListAnimator = null
        background = ripple(Color.TRANSPARENT)
        minHeight = dp(TOUCH_TARGET_DP)
        minimumHeight = dp(TOUCH_TARGET_DP)
        setOnClickListener { onClick() }
    }

    private fun ripple(color: Int) =
        RippleDrawable(ColorStateList.valueOf(Color.GRAY), pillBackground(color), pillBackground(Color.WHITE))

    private fun showMoments(found: List<Moment<Capture>>?) {
        val wantedKey = shownMoment()?.key ?: restoredKey
        if (found != moments) {
            playingPage?.stopVideo()
            val previousPosition = pager.currentItem
            moments.clear()
            moments.addAll(found.orEmpty())
            pages.notifyDataSetChanged()
            filmstrip.show(moments)
            // Hasil yang tadi dilihat bisa sudah dihapus; tetap di sekitar posisi itu
            val position = moments.indexOfFirst { it.key == wantedKey }
                .takeIf { it >= 0 } ?: previousPosition.coerceAtMost(moments.lastIndex)
            if (position >= 0) {
                pager.setCurrentItem(position, false)
                filmstrip.center(position)
            }
        }
        emptyText.setText(if (found == null) R.string.captures_unreadable else R.string.no_captures)
        emptyText.visibility = if (moments.isEmpty()) View.VISIBLE else View.GONE
        // Tanpa hasil tidak ada gambar untuk diketuk, jadi tombol kembali harus tampil
        if (moments.isEmpty()) areControlsShown = true
        showControls()
        showShownMoment()
    }

    /** Judul, pilihan versi, dan gambar kecil mengikuti halaman yang tampil. */
    private fun showShownMoment() {
        val moment = shownMoment()
        dateText.text = moment?.let { formatCaptureDate(it.takenAt) }
        timeText.text = moment?.let { formatCaptureTime(it.takenAt) }
        shareButton.visibility = if (moment == null) View.INVISIBLE else View.VISIBLE
        galleryButton.visibility = shareButton.visibility
        showSegments()
        if (moment == null) return
        filmstrip.select(pager.currentItem)
        if (pager.scrollState == ViewPager2.SCROLL_STATE_IDLE) filmstrip.center(pager.currentItem)
    }

    private fun showSegments() {
        val isOffered = shownMoment()?.hasBothVersions == true && playingPage == null
        segments.visibility = if (isOffered) View.VISIBLE else View.INVISIBLE
        for ((segment, isPortrait) in listOf(landscapeSegment to false, portraitSegment to true)) {
            val isChosen = isPortrait == isPortraitChosen
            segment.isSelected = isChosen
            segment.setTextColor(if (isChosen) Color.BLACK else Color.WHITE)
            segment.background = ripple(if (isChosen) ACCENT_COLOR else Color.TRANSPARENT)
        }
    }

    private fun chooseVersion(isPortrait: Boolean) {
        if (isPortrait == isPortraitChosen) return
        isPortraitChosen = isPortrait
        pages.notifyDataSetChanged()
        showSegments()
    }

    private fun toggleControls() {
        if (moments.isEmpty()) return
        areControlsShown = !areControlsShown
        showControls()
        pages.notifyItemRangeChanged(0, moments.size, CONTROLS_CHANGED)
    }

    private fun showControls() {
        val visibility = if (areControlsShown) View.VISIBLE else View.INVISIBLE
        topBar.visibility = visibility
        bottomBar.visibility = if (moments.isEmpty()) View.INVISIBLE else visibility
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
        override fun getItemCount() = moments.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = CapturePage(parent.context).also { page ->
            page.itemView.setOnClickListener { toggleControls() }
            page.onVideoChanged = { video ->
                playingPage = page.takeIf { video != null }
                playbackBar.control(video)
                showSegments()
            }
        }

        override fun onBindViewHolder(holder: CapturePage, position: Int) {
            val capture = moments[position].version(isPortraitChosen)
            val kind = if (capture.isVideo) R.string.video_page else R.string.photo_page
            // Sisi terpanjang layar, supaya tetap tajam setelah HP diputar
            val screenSize = resources.displayMetrics
            holder.areControlsShown = areControlsShown
            holder.show(
                capture,
                getString(kind, position + 1, moments.size),
                pictureLoader,
                maxOf(screenSize.widthPixels, screenSize.heightPixels),
            )
        }

        override fun onBindViewHolder(holder: CapturePage, position: Int, payloads: List<Any>) {
            if (payloads.isEmpty()) onBindViewHolder(holder, position) else holder.areControlsShown = areControlsShown
        }

        override fun onViewRecycled(holder: CapturePage) = holder.clear()

        override fun onViewDetachedFromWindow(holder: CapturePage) = holder.stopVideo()
    }
}
