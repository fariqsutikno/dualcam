package com.fariq.dualcam.record

import android.content.Context
import com.fariq.dualcam.Config
import com.fariq.dualcam.gl.RenderPipeline
import com.fariq.dualcam.storage.VideoFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Satu sesi rekaman: dua video, satu audio. */
class DualRecorder(context: Context, private val pipeline: RenderPipeline) {
    private val name = "KA_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    private val landscapeWriter = Mp4Writer(VideoFile(context, "${name}_landscape"))
    private val portraitWriter = Mp4Writer(VideoFile(context, "${name}_portrait"))
    private val landscape = VideoEncoder(
        Config.LANDSCAPE_WIDTH, Config.LANDSCAPE_HEIGHT, Config.LANDSCAPE_BITRATE, landscapeWriter,
    )
    private val portrait = VideoEncoder(
        Config.PORTRAIT_WIDTH, Config.PORTRAIT_HEIGHT, Config.PORTRAIT_BITRATE, portraitWriter,
    )
    private val audio = AudioEncoder(listOf(landscapeWriter, portraitWriter))

    fun start() {
        landscape.start()
        portrait.start()
        audio.start()
        pipeline.startOutputs(landscape.surface, portrait.surface)
    }

    /** @return true kalau kedua file tersimpan. */
    fun stop(): Boolean {
        pipeline.stopOutputs()
        audio.stop()
        landscape.stop()
        portrait.stop()
        val first = landscapeWriter.close()
        val second = portraitWriter.close()
        return first && second
    }
}
