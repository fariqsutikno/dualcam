package com.fariq.dualcam.gl

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.fariq.dualcam.CenterCrop
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.landscapeCrop
import com.fariq.dualcam.portraitCrop
import java.util.concurrent.CountDownLatch

/** Pipeline dilepas, biasanya karena aplikasi ditinggalkan saat rekaman masih disiapkan. */
class PipelineReleasedException : IllegalStateException("Pipeline sudah dilepas")

/** Surface encoder beserta ukuran gambarnya. */
class VideoOutput(val surface: Surface, val size: PixelSize)

/**
 * Satu frame kamera digambar ke layar, encoder landscape, dan encoder portrait.
 * Boleh dipanggil dari thread mana pun; semua state hanya disentuh di thread render.
 */
class RenderPipeline(preview: Surface, private var previewWidth: Int, private var previewHeight: Int) {
    private class Target(val surface: EGLSurface, val size: PixelSize, val isPortrait: Boolean)

    private val thread = HandlerThread("render").apply { start() }
    private val handler = Handler(thread.looper)
    private val matrix = FloatArray(16)
    private val recording = mutableListOf<Target>()
    private var frameClock = FrameClock()
    private var onOutputFailure: (isPortrait: Boolean, Throwable) -> Unit = { _, _ -> }

    private lateinit var egl: EglCore
    private lateinit var shader: CameraShader
    private lateinit var screen: EGLSurface

    // Input lama tetap hidup sampai kamera selesai memakainya; hanya yang terbaru digambar
    private val cameraInputs = mutableMapOf<Surface, SurfaceTexture>()
    private var drawnTexture: SurfaceTexture? = null
    private var isReleased = false

    /** Ukuran sumber kamera yang sedang digambar. */
    @Volatile var sourceSize = PixelSize(1920, 1080)
        private set

    /** Menentukan hasil rekaman; layar selalu digambar tegak. Jangan diubah selama merekam. */
    @Volatile var hold = HoldOrientation.UPRIGHT

    init {
        runBlocking {
            egl = EglCore()
            screen = egl.createWindow(preview)
            egl.makeCurrent(screen)
            shader = CameraShader()
        }
    }

    /** @return Surface tujuan kamera, atau null kalau pipeline sudah dilepas. */
    fun openCameraInput(width: Int, height: Int): Surface? {
        var surface: Surface? = null
        runBlocking {
            if (isReleased) return@runBlocking
            val texture = SurfaceTexture(shader.textureId)
            texture.setDefaultBufferSize(width, height)
            texture.setOnFrameAvailableListener({ drawFrame(it) }, handler)
            drawnTexture = texture
            sourceSize = PixelSize(width, height)
            surface = Surface(texture).also { cameraInputs[it] = texture }
        }
        return surface
    }

    fun resizePreview(width: Int, height: Int) {
        runBlocking {
            previewWidth = width
            previewHeight = height
        }
    }

    /** Dipanggil setelah kamera menyatakan selesai memakai [surface]. */
    fun closeCameraInput(surface: Surface) {
        runBlocking {
            val texture = cameraInputs.remove(surface) ?: return@runBlocking
            if (texture === drawnTexture) drawnTexture = null
            texture.release()
            surface.release()
            if (isReleased && cameraInputs.isEmpty()) shutDown()
        }
    }

    private fun drawFrame(source: SurfaceTexture) {
        if (isReleased || source !in cameraInputs.values) return
        egl.makeCurrent(screen)
        // Input lama tetap dikuras supaya kamera tidak tertahan saat menutupnya
        source.updateTexImage()
        if (source !== drawnTexture) return
        source.getTransformMatrix(matrix)
        shader.draw(matrix, previewWidth, previewHeight, HoldOrientation.UPRIGHT, CenterCrop(1f, 1f))
        egl.swap(screen)
        if (recording.isNotEmpty()) drawOutputs(frameClock.timeNs(source.timestamp, System.nanoTime()))
    }

    // Satu tujuan yang rusak dilepas; preview dan tujuan lain jalan terus
    private fun drawOutputs(timeNs: Long) {
        val targets = recording.iterator()
        for (target in targets) {
            try {
                check(egl.makeCurrent(target.surface)) { eglFailure("eglMakeCurrent") }
                draw(target)
                check(egl.swap(target.surface, timeNs)) { eglFailure("eglSwapBuffers") }
            } catch (e: Exception) {
                targets.remove()
                egl.destroy(target.surface)
                onOutputFailure(target.isPortrait, e)
            }
        }
    }

    private fun eglFailure(call: String) = "$call gagal (0x${Integer.toHexString(EGL14.eglGetError())})"

    private fun draw(target: Target) {
        val crop = if (target.isPortrait) portraitCrop(sourceSize, hold) else landscapeCrop(sourceSize, hold)
        shader.draw(matrix, target.size.width, target.size.height, hold, crop)
    }

    /** @param onFailure dipanggil di thread render; tidak boleh menunggu apa pun. */
    fun startOutputs(landscape: VideoOutput, portrait: VideoOutput, onFailure: (isPortrait: Boolean, Throwable) -> Unit) {
        val isPosted = runBlocking {
            if (isReleased) throw PipelineReleasedException()
            frameClock = FrameClock()
            onOutputFailure = onFailure
            addOutput(landscape, isPortrait = false)
            addOutput(portrait, isPortrait = true)
        }
        if (!isPosted) throw PipelineReleasedException()
    }

    private fun addOutput(output: VideoOutput, isPortrait: Boolean) {
        val window = egl.createWindow(output.surface)
        check(window != EGL14.EGL_NO_SURFACE) { eglFailure("eglCreateWindowSurface") }
        recording += Target(window, output.size, isPortrait)
    }

    fun stopOutputs() {
        runBlocking { destroyOutputs() }
    }

    /** Layar dan encoder langsung dilepas; thread dan EGL menunggu semua input kamera ditutup. */
    fun release() {
        runBlocking {
            if (isReleased) return@runBlocking
            isReleased = true
            cameraInputs.values.forEach { it.setOnFrameAvailableListener(null) }
            destroyOutputs()
            egl.destroy(screen)
            if (cameraInputs.isEmpty()) shutDown()
        }
    }

    private fun destroyOutputs() {
        recording.forEach { egl.destroy(it.surface) }
        recording.clear()
    }

    private fun shutDown() {
        egl.release()
        thread.quitSafely()
    }

    /** @return false kalau thread render sudah berhenti, sehingga [block] tidak dijalankan. */
    private fun runBlocking(block: () -> Unit): Boolean {
        val latch = CountDownLatch(1)
        var error: Throwable? = null
        val isPosted = handler.post {
            try { block() } catch (e: Throwable) { error = e }
            latch.countDown()
        }
        if (!isPosted) return false
        latch.await()
        error?.let { throw it }
        return true
    }
}
