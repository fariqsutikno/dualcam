package com.fariq.dualcam.gl

import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.opengl.EGL14
import android.os.Handler
import com.fariq.dualcam.PixelSize
import java.nio.ByteBuffer

private const val BYTES_PER_PIXEL = 4

// Gambar disalin lalu langsung ditutup, jadi satu cadangan sudah cukup
private const val MAX_IMAGES = 2

/** Satu area foto, RGBA dengan baris atas lebih dulu. */
class FramePixels(val rgba: ByteBuffer, val size: PixelSize)

/**
 * Tujuan gambar satu area foto yang pikselnya disalin di [copyHandler], bukan di thread render.
 * Dibuat, digambar, dan ditutup di thread render.
 */
internal class AreaReader(private val egl: EglCore, val size: PixelSize, private val copyHandler: Handler) {
    private val reader = ImageReader.newInstance(size.width, size.height, PixelFormat.RGBA_8888, MAX_IMAGES)
    private val surface = egl.createWindow(reader.surface)

    init {
        if (surface == EGL14.EGL_NO_SURFACE) {
            reader.close()
            error("Surface foto ditolak (0x${Integer.toHexString(EGL14.eglGetError())})")
        }
    }

    /**
     * Pemanggil memasang lagi surface miliknya setelah ini.
     *
     * @param onCopied dipanggil di [copyHandler].
     */
    fun draw(render: () -> Unit, onCopied: (Result<FramePixels>) -> Unit) {
        reader.setOnImageAvailableListener({
            onCopied(runCatching { checkNotNull(reader.acquireNextImage()) { "Gambar foto kosong" }.use(::copyPixels) })
        }, copyHandler)
        check(egl.makeCurrent(surface)) { "eglMakeCurrent foto gagal" }
        render()
        check(egl.swap(surface)) { "eglSwapBuffers foto gagal" }
    }

    fun close() {
        egl.destroy(surface)
        // Di thread penyalin, supaya buffer tidak dicabut selagi disalin
        copyHandler.post { reader.close() }
    }

    private fun copyPixels(image: Image): FramePixels {
        val plane = image.planes[0]
        val rgba = ByteBuffer.allocateDirect(size.width * size.height * BYTES_PER_PIXEL)
        copyPackedPixels(plane.buffer, plane.rowStride, plane.pixelStride, size, rgba)
        return FramePixels(rgba, size)
    }
}

/** Menyalin RGBA dari buffer yang barisnya atau pikselnya berjarak menjadi rapat. */
internal fun copyPackedPixels(
    source: ByteBuffer,
    rowStride: Int,
    pixelStride: Int,
    size: PixelSize,
    destination: ByteBuffer,
) {
    val rowBytes = size.width * BYTES_PER_PIXEL
    val row = source.duplicate()
    // Baris terakhir boleh lebih pendek dari rowStride, jadi batasnya dipasang per potongan
    fun copy(from: Int, length: Int) {
        row.limit(from + length).position(from)
        destination.put(row)
    }
    for (y in 0 until size.height) {
        if (pixelStride == BYTES_PER_PIXEL) {
            copy(y * rowStride, rowBytes)
        } else {
            for (x in 0 until size.width) copy(y * rowStride + x * pixelStride, BYTES_PER_PIXEL)
        }
    }
}
