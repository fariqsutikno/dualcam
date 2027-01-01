package com.fariq.dualcam.gl

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Surface
import com.fariq.dualcam.Config
import com.fariq.dualcam.Crop
import com.fariq.dualcam.FramePosition
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.Stamp
import com.fariq.dualcam.landscapeCrop
import com.fariq.dualcam.photo.framePhotoSize
import com.fariq.dualcam.portraitCrop
import com.fariq.dualcam.record.RecordingClock
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch

private const val LOG_TAG = "RenderPipeline"
private const val BYTES_PER_PIXEL = 4

// Reader menahan 1-3 buffer grafis seukuran foto per area (sepasang sekitar 23 MB),
// jadi dilepas kalau sudah tidak ada foto beruntun
private const val AREA_READER_IDLE_MS = 30_000L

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

    private class FrameCapture(
        val hold: HoldOrientation,
        val position: FramePosition,
        val source: PixelSize,
        val onCaptured: (landscape: FramePixels?, portrait: FramePixels?) -> Unit,
    ) {
        // Area ditandai isPortrait
        val undrawn = mutableListOf(false, true)
        val uncopied = mutableSetOf<Boolean>()
        var landscape: FramePixels? = null
        var portrait: FramePixels? = null
    }

    private var capture: FrameCapture? = null
    private val captureTimeout = Runnable {
        // Gambar yang tidak pernah datang: foto berikutnya memakai glReadPixels
        if (capture?.uncopied?.isNotEmpty() == true) isAreaReaderRejected = true
        finishCapture()
    }
    private val areaReaders = mutableMapOf<Boolean, AreaReader>()
    private val closeIdleReaders = Runnable { closeAreaReaders() }
    private var isAreaReaderRejected = false
    private val copyThread = HandlerThread("photo-copy").apply { start() }
    private val copyHandler = Handler(copyThread.looper)
    // Tanpa prioritas ini render thread kalah antre dari layanan kamera dan frame terlewat
    private val thread = HandlerThread("render", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val matrix = FloatArray(16)
    private val recording = mutableListOf<Target>()
    private var frameClock = FrameClock()
    private var recordingClock = RecordingClock()
    private var onOutputFailure: (isPortrait: Boolean, Throwable) -> Unit = { _, _ -> }

    private lateinit var egl: EglCore
    private lateinit var shader: CameraShader
    private lateinit var screen: EGLSurface
    private var timestampOverlay: TimestampOverlay? = null
    private var isTimestampBroken = false

    // Input lama tetap hidup sampai kamera selesai memakainya; hanya yang terbaru digambar
    private val cameraInputs = mutableMapOf<Surface, SurfaceTexture>()
    private var drawnTexture: SurfaceTexture? = null
    private var isReleased = false

    /** Ukuran sumber kamera yang sedang digambar. */
    @Volatile var sourceSize = PixelSize(1920, 1080)
        private set

    /** Menentukan hasil rekaman; layar selalu digambar tegak. Jangan diubah selama merekam. */
    @Volatile var hold = HoldOrientation.UPRIGHT

    /** Geseran area video dan foto; boleh diubah selagi merekam. */
    @Volatile var framePosition = FramePosition()

    /** Tanggal dan watermark hanya dicetak di video; layar tetap bersih. */
    @Volatile var stamp = Stamp()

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
        shader.draw(matrix, previewWidth, previewHeight, HoldOrientation.UPRIGHT, Crop(1f, 1f))
        egl.swap(screen)
        // Dibaca sekali supaya kedua video memakai posisi yang sama di satu frame
        val position = framePosition
        if (recording.isNotEmpty()) {
            val capturedNs = frameClock.timeNs(source.timestamp, System.nanoTime())
            // Saat jeda frame tidak dikirim ke encoder; layar dan foto jalan terus
            recordingClock.recordingTimeNs(capturedNs)?.let { drawOutputs(position, it) }
        }
        capture?.let(::captureAreas)
    }

    /**
     * Kedua area diambil dari dua frame berurutan pada piksel asli sumber. [onCaptured] dipanggil
     * tepat sekali, di thread mana pun, dan tidak boleh menunggu apa pun; area yang gagal null.
     */
    fun captureFrame(
        hold: HoldOrientation,
        position: FramePosition,
        onCaptured: (landscape: FramePixels?, portrait: FramePixels?) -> Unit,
    ) {
        val request = FrameCapture(hold, position, sourceSize, onCaptured)
        val isPosted = handler.post {
            if (isReleased || drawnTexture == null || capture != null) {
                onCaptured(null, null)
            } else {
                capture = request
                handler.removeCallbacks(closeIdleReaders)
                handler.postDelayed(captureTimeout, Config.PHOTO_TIMEOUT_MS)
            }
        }
        if (!isPosted) onCaptured(null, null)
    }

    // Lewat reader semua area diambil dari frame ini. Cadangan glReadPixels menahan thread render,
    // jadi hanya satu area per frame.
    private fun captureAreas(request: FrameCapture) {
        if (request.undrawn.isEmpty()) return
        if (request.source != sourceSize) return finishCapture()
        while (!isAreaReaderRejected && request.undrawn.isNotEmpty()) drawToReader(request, request.undrawn.first())
        if (isAreaReaderRejected && request.undrawn.isNotEmpty()) {
            val isPortrait = request.undrawn.removeAt(0)
            val pixels = try {
                readArea(request, isPortrait)
            } catch (e: Throwable) {
                // Termasuk OutOfMemoryError: foto tidak boleh menjatuhkan rekaman
                Log.e(LOG_TAG, "Gagal mengambil foto dari frame", e)
                null
            }
            keepArea(request, isPortrait, pixels)
        }
    }

    private fun drawToReader(request: FrameCapture, isPortrait: Boolean) {
        try {
            val size = framePhotoSize(request.source, request.hold, isPortrait)
            val reader = areaReaders[isPortrait]?.takeIf { it.size == size } ?: run {
                areaReaders.remove(isPortrait)?.close()
                AreaReader(egl, size, copyHandler).also { areaReaders[isPortrait] = it }
            }
            reader.draw(
                render = { shader.draw(matrix, size.width, size.height, request.hold, crop(request, isPortrait)) },
                onCopied = { copied -> handler.post { receiveArea(request, isPortrait, copied) } },
            )
            request.undrawn.remove(isPortrait)
            request.uncopied.add(isPortrait)
        } catch (e: Throwable) {
            Log.e(LOG_TAG, "Reader foto ditolak, memakai glReadPixels", e)
            isAreaReaderRejected = true
            areaReaders.remove(isPortrait)?.close()
        } finally {
            egl.makeCurrent(screen)
        }
    }

    private fun receiveArea(request: FrameCapture, isPortrait: Boolean, copied: Result<FramePixels>) {
        // Foto yang sudah selesai karena batas waktu atau pipeline dilepas
        if (request !== capture || !request.uncopied.remove(isPortrait)) return
        val error = copied.exceptionOrNull()
        if (error != null) Log.e(LOG_TAG, "Gagal menyalin foto", error)
        if (error == null || error is OutOfMemoryError) {
            keepArea(request, isPortrait, copied.getOrNull())
        } else {
            // HP menolak jalur reader; area ini dibaca ulang di frame berikutnya
            isAreaReaderRejected = true
            request.undrawn.add(isPortrait)
        }
    }

    private fun keepArea(request: FrameCapture, isPortrait: Boolean, pixels: FramePixels?) {
        if (isPortrait) request.portrait = pixels else request.landscape = pixels
        if (request.undrawn.isEmpty() && request.uncopied.isEmpty()) finishCapture()
    }

    private fun crop(request: FrameCapture, isPortrait: Boolean) = if (isPortrait) {
        portraitCrop(request.source, request.hold, request.position)
    } else {
        landscapeCrop(request.source, request.hold, request.position)
    }

    private fun readArea(request: FrameCapture, isPortrait: Boolean): FramePixels {
        val size = framePhotoSize(request.source, request.hold, isPortrait)
        val buffer = ByteBuffer.allocateDirect(size.width * size.height * BYTES_PER_PIXEL)
        withFramebuffer(size) {
            shader.draw(matrix, size.width, size.height, request.hold, crop(request, isPortrait), isFlipped = true)
            GLES20.glReadPixels(0, 0, size.width, size.height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
            val error = GLES20.glGetError()
            check(error == GLES20.GL_NO_ERROR) { "glReadPixels gagal (0x${Integer.toHexString(error)})" }
        }
        return FramePixels(buffer, size)
    }

    // Framebuffer 0 dipasang lagi, jadi gambar ke layar dan encoder tidak terpengaruh
    private fun withFramebuffer(size: PixelSize, action: () -> Unit) {
        val texture = IntArray(1)
        val framebuffer = IntArray(1)
        GLES20.glGenTextures(1, texture, 0)
        GLES20.glGenFramebuffers(1, framebuffer, 0)
        try {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0])
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, size.width, size.height, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null,
            )
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer[0])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, texture[0], 0,
            )
            check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE) {
                "Framebuffer foto ditolak"
            }
            // Buang galat lama supaya pemeriksaan setelah membaca hanya melihat miliknya
            GLES20.glGetError()
            action()
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            GLES20.glDeleteFramebuffers(1, framebuffer, 0)
            GLES20.glDeleteTextures(1, texture, 0)
        }
    }

    private fun finishCapture() {
        val request = capture ?: return
        capture = null
        handler.removeCallbacks(captureTimeout)
        // Gambar yang terlambat tidak boleh masuk ke foto berikutnya
        if (request.uncopied.isNotEmpty()) closeAreaReaders() else handler.postDelayed(closeIdleReaders, AREA_READER_IDLE_MS)
        request.onCaptured(request.landscape, request.portrait)
    }

    private fun closeAreaReaders() {
        areaReaders.values.forEach { it.close() }
        areaReaders.clear()
    }

    // Satu tujuan yang rusak dilepas; preview dan tujuan lain jalan terus
    private fun drawOutputs(position: FramePosition, timeNs: Long) {
        val targets = recording.iterator()
        // Sekali per frame supaya kedua video menunjukkan detik yang sama
        val drawnAtMs = System.currentTimeMillis()
        val printed = stamp
        for (target in targets) {
            try {
                check(egl.makeCurrent(target.surface)) { eglFailure("eglMakeCurrent") }
                draw(target, position)
                if (!printed.isEmpty) drawStamp(target.size, printed, drawnAtMs)
                check(egl.swap(target.surface, timeNs)) { eglFailure("eglSwapBuffers") }
            } catch (e: Exception) {
                targets.remove()
                egl.destroy(target.surface)
                onOutputFailure(target.isPortrait, e)
            }
        }
    }

    private fun eglFailure(call: String) = "$call gagal (0x${Integer.toHexString(EGL14.eglGetError())})"

    private fun draw(target: Target, position: FramePosition) {
        val crop = if (target.isPortrait) {
            portraitCrop(sourceSize, hold, position)
        } else {
            landscapeCrop(sourceSize, hold, position)
        }
        shader.draw(matrix, target.size.width, target.size.height, hold, crop)
    }

    // Tulisan bukan alasan untuk kehilangan video, jadi galatnya tidak sampai ke onOutputFailure
    private fun drawStamp(output: PixelSize, printed: Stamp, timeMs: Long) {
        if (isTimestampBroken) return
        try {
            val overlay = timestampOverlay ?: TimestampOverlay().also { timestampOverlay = it }
            overlay.draw(output, printed, timeMs)
        } catch (e: Throwable) {
            // Termasuk OutOfMemoryError
            Log.e(LOG_TAG, "Tulisan waktu tidak bisa digambar", e)
            isTimestampBroken = true
            GLES20.glDisable(GLES20.GL_BLEND)
        }
    }

    /** @param onFailure dipanggil di thread render; tidak boleh menunggu apa pun. */
    fun startOutputs(
        landscape: VideoOutput,
        portrait: VideoOutput,
        clock: RecordingClock,
        onFailure: (isPortrait: Boolean, Throwable) -> Unit,
    ) {
        val isPosted = runBlocking {
            if (isReleased) throw PipelineReleasedException()
            frameClock = FrameClock()
            recordingClock = clock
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
            finishCapture()
            handler.removeCallbacks(closeIdleReaders)
            closeAreaReaders()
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
        timestampOverlay?.release()
        egl.release()
        copyThread.quitSafely()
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
