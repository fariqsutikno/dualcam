package com.fariq.dualcam.record

import android.content.Context
import android.media.MediaFormat
import android.util.Log
import com.fariq.dualcam.VideoSize
import com.fariq.dualcam.gl.RenderPipeline
import com.fariq.dualcam.gl.VideoOutput
import com.fariq.dualcam.storage.VideoFile
import com.fariq.dualcam.videoSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val LOG_TAG = "DualRecorder"
private const val PRE_ROLL_US = 5_000_000L
// Batas pengaman per file; 6 detik pada 16 Mbps sekitar 12 MB
private const val MAX_HELD_BYTES = 24_000_000

/**
 * Satu sesi rekaman: dua video, satu audio. [start] menyalakan encoder, [record] membuat filenya.
 * Rekaman biasa memanggil [record] dulu; siaga memanggil [start] saja, dan [record] saat REKAM.
 * Semuanya di thread worker rekaman. [onFailure] bisa datang dari thread mana pun.
 */
class DualRecorder(
    private val context: Context,
    private val pipeline: RenderPipeline,
    private val fps: Int,
    private val clock: RecordingClock,
    private var onFailure: (Throwable) -> Unit,
) {
    // Dijalankan terbalik: sumber daya yang dibuat terakhir dilepas lebih dulu
    private val releaseSteps = mutableListOf<() -> Unit>()
    private val landscapeHold = SampleHold<MediaFormat>(PRE_ROLL_US, MAX_HELD_BYTES)
    private val portraitHold = SampleHold<MediaFormat>(PRE_ROLL_US, MAX_HELD_BYTES)
    private var landscapeWriter: Mp4Writer? = null
    private var portraitWriter: Mp4Writer? = null
    private var failure: Throwable? = null
    @Volatile private var isRecordingToFiles = false

    /** Kalau melempar, semua yang sudah dibuat sudah dilepas lagi. */
    fun start() = orStop {
        val source = pipeline.sourceSize
        val hold = pipeline.hold
        val landscape = createVideoEncoder(videoSize(source, isPortrait = false, hold, fps), landscapeHold)
        val portrait = createVideoEncoder(videoSize(source, isPortrait = true, hold, fps), portraitHold)
        val audio = AudioEncoder(
            listOf(landscapeHold, portraitHold), clock, ::report,
            // Rekaman biasa tetap jalan dengan suara senyap; hanya siaga yang mengalah
            onSilenced = { if (!isRecordingToFiles) report(MicrophoneFailure("Mikrofon diambil aplikasi lain")) },
        )
        releaseSteps += audio::stop
        // Sebagian HP baru menolak saat dinyalakan, misalnya kehabisan sumber daya di 60 fps
        try {
            landscape.start()
            portrait.start()
        } catch (e: Exception) {
            throw EncoderRejected(e)
        }
        audio.start()
        releaseSteps += pipeline::stopOutputs
        pipeline.startOutputs(
            VideoOutput(landscape.surface, landscape.size),
            VideoOutput(portrait.surface, portrait.size),
            clock,
        ) { isPortrait, error ->
            (if (isPortrait) portraitHold else landscapeHold).markBroken()
            report(error)
        }
    }

    /** Membuat kedua file bernama waktu sekarang. Kalau melempar, semua sudah dilepas. */
    fun record() = orStop {
        isRecordingToFiles = true
        val name = "KA_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val landscape = Mp4Writer(VideoFile(context, "${name}_landscape")).also { landscapeWriter = it }
        val portrait = Mp4Writer(VideoFile(context, "${name}_portrait")).also { portraitWriter = it }
        landscapeHold.attach(landscape)
        portraitHold.attach(portrait)
    }

    /**
     * Mengalihkan kabar gagal ke rekaman yang memakai perekam siaga ini.
     *
     * @return false kalau siaganya sudah gagal, sehingga tidak boleh dipakai.
     */
    @Synchronized
    fun takeOver(onFailure: (Throwable) -> Unit): Boolean {
        if (failure != null) return false
        // Mulai sekarang mikrofon yang dibisukan tidak lagi dianggap kegagalan
        isRecordingToFiles = true
        this.onFailure = onFailure
        return true
    }

    // File ditutup setelah encoder berhenti, supaya ekornya ikut tertulis. File tanpa video dihapus
    fun stop(): SaveReport {
        releaseAll()
        val report = SaveReport(close(landscapeWriter), close(portraitWriter))
        landscapeWriter = null
        portraitWriter = null
        return report
    }

    private fun close(writer: Mp4Writer?): SaveOutcome = writer?.let {
        runCatching(it::close).onFailure { e -> Log.e(LOG_TAG, "Gagal menutup file", e) }.getOrNull()
    } ?: SaveOutcome.FAILED

    private inline fun orStop(action: () -> Unit) {
        try {
            action()
        } catch (e: Throwable) {
            Log.e(LOG_TAG, "Gagal memulai rekaman", e)
            stop()
            throw e
        }
    }

    private fun createVideoEncoder(video: VideoSize, sink: SampleSink<MediaFormat>): VideoEncoder {
        val encoder = try {
            VideoEncoder(video.pixels, video.bitrate, fps, sink, ::report)
        } catch (e: Exception) {
            val fallback = video.fallback ?: throw EncoderRejected(e)
            Log.w(LOG_TAG, "Encoder menolak ${video.pixels}, memakai ${fallback.pixels}", e)
            return createVideoEncoder(fallback, sink)
        }
        releaseSteps += encoder::stop
        return encoder
    }

    @Synchronized
    private fun report(error: Throwable) {
        Log.e(LOG_TAG, "Rekaman gagal", error)
        failure = error
        onFailure(error)
    }

    // Satu langkah yang gagal tidak boleh menahan penutupan file
    private fun releaseAll() {
        releaseSteps.asReversed().forEach { release ->
            runCatching(release).onFailure { Log.e(LOG_TAG, "Gagal melepas sumber daya", it) }
        }
        releaseSteps.clear()
    }
}
