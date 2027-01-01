package com.fariq.dualcam.record

import android.content.Context
import android.util.Log
import com.fariq.dualcam.Config
import com.fariq.dualcam.gl.RenderPipeline
import com.fariq.dualcam.storage.VideoFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val LOG_TAG = "DualRecorder"

/** Satu sesi rekaman: dua video, satu audio. [onFailure] bisa datang dari thread mana pun. */
class DualRecorder(
    private val context: Context,
    private val pipeline: RenderPipeline,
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
            val landscape = createVideoEncoder(
                Config.LANDSCAPE_WIDTH, Config.LANDSCAPE_HEIGHT, Config.LANDSCAPE_BITRATE, landscapeWriter,
            )
            val portrait = createVideoEncoder(
                Config.PORTRAIT_WIDTH, Config.PORTRAIT_HEIGHT, Config.PORTRAIT_BITRATE, portraitWriter,
            )
            val audio = AudioEncoder(listOf(landscapeWriter, portraitWriter), ::report)
            releaseSteps += audio::stop
            landscape.start()
            portrait.start()
            audio.start()
            releaseSteps += pipeline::stopOutputs
            pipeline.startOutputs(landscape.surface, portrait.surface) { isPortrait, error ->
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

    private fun createVideoEncoder(width: Int, height: Int, bitrate: Int, writer: Mp4Writer) =
        VideoEncoder(width, height, bitrate, writer, ::report).also { releaseSteps += it::stop }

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
