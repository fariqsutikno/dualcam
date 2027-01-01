package com.fariq.dualcam.viewer

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.util.Log
import android.util.Size
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.fariq.dualcam.R
import com.fariq.dualcam.storage.Capture
import com.fariq.dualcam.storage.Moment
import com.fariq.dualcam.ui.ACCENT_COLOR
import com.fariq.dualcam.ui.CONTROL_COLOR
import com.fariq.dualcam.ui.TOUCH_TARGET_DP
import com.fariq.dualcam.ui.dp
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future

private const val LOG_TAG = "Filmstrip"
private const val THUMBNAIL_HEIGHT_DP = TOUCH_TARGET_DP + 8
private const val GAP_DP = 3
private const val CORNER_DP = 6
private const val OUTLINE_DP = 2
private const val VIDEO_MARK_DP = 18
private const val UNCHOSEN_ALPHA = 0.55f
private const val SELECTION_ONLY = "selection"

/** Deretan gambar kecil; yang dipilih selalu di tengah. */
class Filmstrip(context: Context, private val loader: ExecutorService, onTap: (Int) -> Unit) :
    RecyclerView(context) {
    private val thumbnails = Thumbnails(onTap)
    private val row = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
    private val itemWidthPx = context.dp(TOUCH_TARGET_DP)
    private var chosen = 0
    private var moments: List<Moment<Capture>> = emptyList()

    init {
        layoutManager = row
        adapter = thumbnails
        itemAnimator = null
        clipToPadding = false
    }

    fun show(shown: List<Moment<Capture>>) {
        moments = shown
        thumbnails.notifyDataSetChanged()
    }

    fun select(position: Int) {
        val previous = chosen
        chosen = position
        thumbnails.notifyItemChanged(previous, SELECTION_ONLY)
        thumbnails.notifyItemChanged(position, SELECTION_ONLY)
    }

    /** [fraction] bagian jalan menuju gambar berikutnya, supaya ikut selama halaman digeser. */
    fun center(position: Int, fraction: Float = 0f) {
        row.scrollToPositionWithOffset(position, -(fraction * itemWidthPx).toInt())
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        // Ruang kosong di kedua ujung supaya gambar pertama dan terakhir bisa di tengah
        post {
            val side = (width - itemWidthPx) / 2
            setPadding(side, 0, side, 0)
            center(chosen)
        }
    }

    private inner class Thumbnail(context: Context) : ViewHolder(FrameLayout(context)) {
        private val picture = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded().apply { setColor(CONTROL_COLOR) }
            clipToOutline = true
        }
        private val videoMark = ImageView(context).apply { setImageResource(R.drawable.ic_play) }
        private val outline = rounded().apply { setStroke(context.dp(OUTLINE_DP), ACCENT_COLOR) }
        private var loading: Future<*>? = null
        private var cancellation: CancellationSignal? = null

        init {
            val match = ViewGroup.LayoutParams.MATCH_PARENT
            val gap = context.dp(GAP_DP)
            val frame = itemView as FrameLayout
            frame.layoutParams = ViewGroup.LayoutParams(itemWidthPx, context.dp(THUMBNAIL_HEIGHT_DP))
            frame.addView(picture, FrameLayout.LayoutParams(match, match).apply { setMargins(gap, gap, gap, gap) })
            val mark = context.dp(VIDEO_MARK_DP)
            frame.addView(videoMark, FrameLayout.LayoutParams(mark, mark, Gravity.CENTER))
        }

        private fun rounded() = GradientDrawable().apply { cornerRadius = itemView.dp(CORNER_DP).toFloat() }

        fun show(moment: Moment<Capture>) {
            clear()
            val capture = moment.version(isPortrait = false)
            videoMark.visibility = if (capture.isVideo) VISIBLE else GONE
            itemView.contentDescription = context.getString(
                if (capture.isVideo) R.string.video_thumbnail else R.string.photo_thumbnail,
                formatCaptureDate(moment.takenAt), formatCaptureTime(moment.takenAt),
            )
            val signal = CancellationSignal()
            cancellation = signal
            val resolver = context.applicationContext.contentResolver
            val size = Size(itemWidthPx, context.dp(THUMBNAIL_HEIGHT_DP))
            loading = loader.submit {
                val bitmap = try {
                    resolver.loadThumbnail(capture.uri, size, signal)
                } catch (e: OperationCanceledException) {
                    return@submit
                } catch (e: Exception) {
                    // Kotak kosong saja; halamannya sendiri yang bilang filenya tidak terbaca
                    Log.w(LOG_TAG, "Gambar kecil ${capture.uri} tidak terbaca", e)
                    return@submit
                }
                picture.post { if (!signal.isCanceled) picture.setImageBitmap(bitmap) }
            }
        }

        fun showSelection(isChosen: Boolean) {
            itemView.isSelected = isChosen
            picture.alpha = if (isChosen) 1f else UNCHOSEN_ALPHA
            picture.foreground = if (isChosen) outline else null
        }

        fun clear() {
            loading?.cancel(false)
            cancellation?.cancel()
            picture.setImageDrawable(null)
        }
    }

    private inner class Thumbnails(private val onTap: (Int) -> Unit) : Adapter<Thumbnail>() {
        override fun getItemCount() = moments.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Thumbnail(parent.context).also { holder ->
            holder.itemView.setOnClickListener {
                // NO_POSITION selagi daftar diganti
                val position = holder.bindingAdapterPosition
                if (position != NO_POSITION) onTap(position)
            }
        }

        override fun onBindViewHolder(holder: Thumbnail, position: Int) {
            holder.show(moments[position])
            holder.showSelection(position == chosen)
        }

        override fun onBindViewHolder(holder: Thumbnail, position: Int, payloads: List<Any>) {
            if (payloads.isEmpty()) onBindViewHolder(holder, position) else holder.showSelection(position == chosen)
        }

        override fun onViewRecycled(holder: Thumbnail) = holder.clear()
    }
}
