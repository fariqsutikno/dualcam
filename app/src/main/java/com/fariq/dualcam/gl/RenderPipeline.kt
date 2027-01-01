package com.fariq.dualcam.gl

import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.fariq.dualcam.Config
import java.util.concurrent.CountDownLatch

/** Satu frame kamera digambar ke layar, encoder landscape, dan encoder portrait. */
class RenderPipeline(preview: Surface, private val previewWidth: Int, private val previewHeight: Int) {
    private class Target(val surface: EGLSurface, val width: Int, val height: Int, val crop: Float)

    private val thread = HandlerThread("render").apply { start() }
    private val handler = Handler(thread.looper)
    private val matrix = FloatArray(16)
    private val recording = mutableListOf<Target>()

    private lateinit var egl: EglCore
    private lateinit var shader: CameraShader
    private lateinit var screen: Target
    private lateinit var texture: SurfaceTexture

    /** Surface tujuan kamera. */
    lateinit var cameraSurface: Surface
        private set

    @Volatile var flipped = false

    init {
        runBlocking {
            egl = EglCore()
            screen = Target(egl.createWindow(preview), previewWidth, previewHeight, 1f)
            egl.makeCurrent(screen.surface)
            shader = CameraShader()
            texture = SurfaceTexture(shader.textureId).apply {
                setDefaultBufferSize(Config.CAMERA_WIDTH, Config.CAMERA_HEIGHT)
                setOnFrameAvailableListener({ drawFrame() }, handler)
            }
            cameraSurface = Surface(texture)
        }
    }

    private fun drawFrame() {
        if (!cameraSurface.isValid) return
        egl.makeCurrent(screen.surface)
        texture.updateTexImage()
        texture.getTransformMatrix(matrix)
        val timestamp = System.nanoTime() // jam yang sama dengan audio
        draw(screen)
        egl.swap(screen.surface)
        for (target in recording) {
            egl.makeCurrent(target.surface)
            draw(target)
            egl.swap(target.surface, timestamp)
        }
    }

    private fun draw(target: Target) =
        shader.draw(matrix, target.width, target.height, target.crop, flipped)

    fun startOutputs(landscape: Surface, portrait: Surface) = runBlocking {
        recording += Target(egl.createWindow(landscape), Config.LANDSCAPE_WIDTH, Config.LANDSCAPE_HEIGHT, 1f)
        recording += Target(
            egl.createWindow(portrait), Config.PORTRAIT_WIDTH, Config.PORTRAIT_HEIGHT, Config.PORTRAIT_CROP,
        )
    }

    fun stopOutputs() = runBlocking {
        recording.forEach { egl.destroy(it.surface) }
        recording.clear()
    }

    fun release() {
        runBlocking {
            texture.setOnFrameAvailableListener(null)
            cameraSurface.release()
            texture.release()
            recording.forEach { egl.destroy(it.surface) }
            recording.clear()
            egl.destroy(screen.surface)
            egl.release()
        }
        thread.quitSafely()
    }

    private fun runBlocking(block: () -> Unit) {
        val latch = CountDownLatch(1)
        var error: Throwable? = null
        handler.post {
            try { block() } catch (e: Throwable) { error = e }
            latch.countDown()
        }
        latch.await()
        error?.let { throw it }
    }
}
