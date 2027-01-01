package com.fariq.dualcam.gl

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.fariq.dualcam.Config
import java.util.concurrent.CountDownLatch

/** Bagian tengah sumber yang dipakai, dalam sumbu frame landscape (1 = penuh). */
data class SourceCrop(val x: Float, val y: Float)

/** Potong, bukan gepengkan, sumber yang rasionya beda dari frame landscape. */
fun cropToLandscape(sourceWidth: Int, sourceHeight: Int): SourceCrop {
    val sourceAspect = sourceWidth.toFloat() / sourceHeight
    val frameAspect = Config.LANDSCAPE_WIDTH.toFloat() / Config.LANDSCAPE_HEIGHT
    return SourceCrop(
        x = minOf(1f, frameAspect / sourceAspect),
        y = minOf(1f, sourceAspect / frameAspect),
    )
}

/** Pipeline dilepas, biasanya karena aplikasi ditinggalkan saat rekaman masih disiapkan. */
class PipelineReleasedException : IllegalStateException("Pipeline sudah dilepas")

/**
 * Satu frame kamera digambar ke layar, encoder landscape, dan encoder portrait.
 * Boleh dipanggil dari thread mana pun; semua state hanya disentuh di thread render.
 */
class RenderPipeline(preview: Surface, private val previewWidth: Int, private val previewHeight: Int) {
    private class Target(
        val surface: EGLSurface,
        val width: Int,
        val height: Int,
        val crop: Float,
        val isPortrait: Boolean = false,
    )

    private val thread = HandlerThread("render").apply { start() }
    private val handler = Handler(thread.looper)
    private val matrix = FloatArray(16)
    private val recording = mutableListOf<Target>()
    private var frameClock = FrameClock()
    private var onOutputFailure: (isPortrait: Boolean, Throwable) -> Unit = { _, _ -> }

    private lateinit var egl: EglCore
    private lateinit var shader: CameraShader
    private lateinit var screen: Target

    // Input lama tetap hidup sampai kamera selesai memakainya; hanya yang terbaru digambar
    private val cameraInputs = mutableMapOf<Surface, SurfaceTexture>()
    private var drawnTexture: SurfaceTexture? = null
    private var sourceCrop = SourceCrop(1f, 1f)
    private var isReleased = false

    @Volatile var flipped = false

    init {
        runBlocking {
            egl = EglCore()
            screen = Target(egl.createWindow(preview), previewWidth, previewHeight, 1f)
            egl.makeCurrent(screen.surface)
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
            sourceCrop = cropToLandscape(width, height)
            surface = Surface(texture).also { cameraInputs[it] = texture }
        }
        return surface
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
        egl.makeCurrent(screen.surface)
        // Input lama tetap dikuras supaya kamera tidak tertahan saat menutupnya
        source.updateTexImage()
        if (source !== drawnTexture) return
        source.getTransformMatrix(matrix)
        draw(screen)
        egl.swap(screen.surface)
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

    private fun draw(target: Target) = shader.draw(
        matrix, target.width, target.height, target.crop * sourceCrop.x, sourceCrop.y, flipped,
    )

    /** @param onFailure dipanggil di thread render; tidak boleh menunggu apa pun. */
    fun startOutputs(landscape: Surface, portrait: Surface, onFailure: (isPortrait: Boolean, Throwable) -> Unit) {
        val isPosted = runBlocking {
            if (isReleased) throw PipelineReleasedException()
            frameClock = FrameClock()
            onOutputFailure = onFailure
            addOutput(landscape, Config.LANDSCAPE_WIDTH, Config.LANDSCAPE_HEIGHT, 1f, isPortrait = false)
            addOutput(portrait, Config.PORTRAIT_WIDTH, Config.PORTRAIT_HEIGHT, Config.PORTRAIT_CROP, isPortrait = true)
        }
        if (!isPosted) throw PipelineReleasedException()
    }

    private fun addOutput(surface: Surface, width: Int, height: Int, crop: Float, isPortrait: Boolean) {
        val window = egl.createWindow(surface)
        check(window != EGL14.EGL_NO_SURFACE) { eglFailure("eglCreateWindowSurface") }
        recording += Target(window, width, height, crop, isPortrait)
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
            egl.destroy(screen.surface)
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
