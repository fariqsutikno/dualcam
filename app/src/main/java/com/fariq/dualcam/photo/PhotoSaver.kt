package com.fariq.dualcam.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.os.Process
import android.util.Log
import com.fariq.dualcam.FramePosition
import com.fariq.dualcam.HoldOrientation
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.Stamp
import com.fariq.dualcam.drawStamp
import com.fariq.dualcam.fittedLayout
import com.fariq.dualcam.gl.FramePixels
import com.fariq.dualcam.storage.savePhoto
import java.util.concurrent.Executor
import java.util.concurrent.Executors

private const val LOG_TAG = "PhotoSaver"
private const val IDLE_SAVE_THREADS = 2

data class PhotoReport(val isLandscapeSaved: Boolean, val isPortraitSaved: Boolean)

/** Memotong, memutar, dan menyimpan pasangan foto di thread sendiri; hasilnya di thread utama. */
class PhotoSaver(private val context: Context) {
    fun saveJpeg(
        jpeg: ByteArray,
        sensorOrientation: Int,
        hold: HoldOrientation,
        position: FramePosition,
        takenAtMs: Long,
        stamp: Stamp,
        onSaved: (PhotoReport) -> Unit,
    ) = savePair(takenAtMs, stamp, worker, Process.THREAD_PRIORITY_DEFAULT, onSaved) { isPortrait ->
        val decoder = openDecoder(jpeg)
        try {
            val stored = PixelSize(decoder.width, decoder.height)
            val rotationToNatural = sensorOrientation + readExifRotation(jpeg)
            decodeUpright(decoder, photoRegion(stored, rotationToNatural, hold, isPortrait, position))
        } finally {
            decoder.recycle()
        }
    }

    /**
     * Selama merekam satu thread latar supaya video tidak tersendat; selain itu dua, supaya foto
     * beruntun cepat tersimpan. Area yang null sudah gagal diambil.
     */
    fun saveFrames(
        landscape: FramePixels?,
        portrait: FramePixels?,
        takenAtMs: Long,
        stamp: Stamp,
        isRecording: Boolean,
        onSaved: (PhotoReport) -> Unit,
    ) {
        val executor = if (isRecording) worker else idleWorkers
        val priority = if (isRecording) Process.THREAD_PRIORITY_BACKGROUND else Process.THREAD_PRIORITY_DEFAULT
        savePair(takenAtMs, stamp, executor, priority, onSaved) { isPortrait ->
            val frame = checkNotNull(if (isPortrait) portrait else landscape) { "Area tidak terambil" }
            Bitmap.createBitmap(frame.size.width, frame.size.height, Bitmap.Config.ARGB_8888).apply {
                copyPixelsFromBuffer(frame.rgba.apply { rewind() })
            }
        }
    }

    // Satu per satu supaya tiap thread hanya punya satu Bitmap hasil; satu gagal, yang lain tetap disimpan
    private fun savePair(
        takenAtMs: Long,
        stamp: Stamp,
        executor: Executor,
        threadPriority: Int,
        onSaved: (PhotoReport) -> Unit,
        createBitmap: (isPortrait: Boolean) -> Bitmap,
    ) {
        executor.execute {
            Process.setThreadPriority(threadPriority)
            fun save(isPortrait: Boolean) = try {
                var bitmap = createBitmap(isPortrait)
                if (!stamp.isEmpty) bitmap = printStamp(bitmap, stamp, takenAtMs)
                try {
                    savePhoto(context, bitmap, takenAtMs, isPortrait)
                } finally {
                    bitmap.recycle()
                }
                true
            } catch (e: Throwable) {
                // Termasuk OutOfMemoryError: foto tidak boleh menjatuhkan rekaman
                Log.e(LOG_TAG, "Gagal menyimpan foto", e)
                false
            }
            val report = PhotoReport(save(isPortrait = false), save(isPortrait = true))
            context.mainExecutor.execute { onSaved(report) }
        }
    }

    /** @return gambar bertulisan; gambar asalnya kalau tulisan gagal, supaya fotonya tetap tersimpan. */
    private fun printStamp(photo: Bitmap, stamp: Stamp, takenAtMs: Long): Bitmap = try {
        // Hasil decode bisa tidak bisa diubah; hanya saat itu disalin
        val writable = if (photo.isMutable) photo else checkNotNull(photo.copy(Bitmap.Config.ARGB_8888, true))
        val lines = stamp.lines(takenAtMs)
        val layout = fittedLayout(lines, PixelSize(writable.width, writable.height))
        Canvas(writable).drawStamp(lines, stamp.corner, layout)
        if (writable !== photo) photo.recycle()
        writable
    } catch (e: Throwable) {
        Log.e(LOG_TAG, "Tanggal atau watermark tidak bisa dicetak ke foto", e)
        photo
    }

    // Pengganti newInstance tanpa isShareable baru ada di Android 12
    @Suppress("DEPRECATION")
    private fun openDecoder(jpeg: ByteArray) = checkNotNull(BitmapRegionDecoder.newInstance(jpeg, 0, jpeg.size, false))

    // Sebagian HP menulis orientasi EXIF walaupun diminta 0
    private fun readExifRotation(jpeg: ByteArray): Int = when (
        ExifInterface(jpeg.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    ) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }

    private fun decodeUpright(decoder: BitmapRegionDecoder, region: PhotoRegion): Bitmap {
        val bounds = Rect(region.left, region.top, region.left + region.width, region.top + region.height)
        val area = checkNotNull(decoder.decodeRegion(bounds, null)) { "JPEG tidak terbaca" }
        if (region.rotationDegrees == 0) return area
        val rotation = Matrix().apply { postRotate(region.rotationDegrees.toFloat()) }
        try {
            return Bitmap.createBitmap(area, 0, 0, area.width, area.height, rotation, true)
        } finally {
            area.recycle()
        }
    }

    private companion object {
        // Seumur aplikasi: foto milik activity lama tetap selesai disimpan
        val worker = Executors.newSingleThreadExecutor()
        val idleWorkers = Executors.newFixedThreadPool(IDLE_SAVE_THREADS)
    }
}
