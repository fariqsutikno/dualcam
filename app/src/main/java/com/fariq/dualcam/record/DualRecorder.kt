package com.fariq.dualcam.record

import android.content.Context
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

/** Satu sesi rekaman: dua video, satu audio. [onFailure] bisa datang dari thread mana pun. */
class DualRecorder(
    private val context: Context,
    private val pipeline: RenderPipeline,
    private val clock: RecordingClock,
    private val onFailure: (Throwable) -> Unit,
) {
    // Dijalankan terbalik: sumber daya yang dibuat terakhir dilepas lebih dulu
    private val releaseSteps = mutableListOf<() -> Unit>()
    private var landscapeOutcome = SaveOutcome.FAILED
    private var portraitOutcome = SaveOutcome.FAILED

    /** Kalau melempar, semua yang sudah dibuat sudah dilepas lagi. */
    fun start() {
        try {
            val name = "KA_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val landscapeWriter = createWriter("${name}_landscape") { landscapeOutcome = it }
            val portraitWriter = createWriter("${name}_portrait") { portraitOutcome = it }
            val source = pipeline.sourceSize
            val hold = pipeline.hold
            val landscape = createVideoEncoder(videoSize(source, isPortrait = false, hold), landscapeWriter)
            val portrait = createVideoEncoder(videoSize(source, isPortrait = true, hold), portraitWriter)
            val audio = AudioEncoder(listOf(landscapeWriter, portraitWriter), clock, ::report)
            releaseSteps += audio::stop
            landscape.start()
            portrait.start()
            audio.start()
            releaseSteps += pipeline::stopOutputs
            pipeline.startOutputs(
                VideoOutput(landscape.surface, landscape.size),
                VideoOutput(portrait.surface, portrait.size),
                clock,
            ) { isPortrait, error ->
                (if (isPortrait) portraitWriter else landscapeWriter).markBroken()
                report(error)
            }
        } catch (e: Throwable) {
            Log.e(LOG_TAG, "Gagal memulai rekaman", e)
            releaseAll()
            throw e
        }
    }

    fun stop(): SaveReport {
        releaseAll()
        return SaveReport(landscapeOutcome, portraitOutcome)
    }

    // File tanpa video dihapus oleh close()
    private fun createWriter(name: String, onClosed: (SaveOutcome) -> Unit): Mp4Writer {
        val writer = Mp4Writer(VideoFile(context, name))
        releaseSteps += { onClosed(writer.close()) }
        return writer
    }

    private fun createVideoEncoder(video: VideoSize, writer: Mp4Writer): VideoEncoder {
        val encoder = try {
            VideoEncoder(video.pixels, video.bitrate, writer, ::report)
        } catch (e: Exception) {
            val fallback = video.fallback ?: throw e
            Log.w(LOG_TAG, "Encoder menolak ${video.pixels}, memakai ${fallback.pixels}", e)
            return createVideoEncoder(fallback, writer)
        }
        releaseSteps += encoder::stop
        return encoder
    }

    private fun report(error: Throwable) {
        Log.e(LOG_TAG, "Rekaman gagal", error)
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
