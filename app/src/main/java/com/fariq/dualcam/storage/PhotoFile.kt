package com.fariq.dualcam.storage

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.ExifInterface
import android.os.Environment
import android.provider.MediaStore
import android.system.Os
import android.system.OsConstants
import com.fariq.dualcam.Config
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal val PHOTO_FOLDER = "${Environment.DIRECTORY_PICTURES}/DualCam"

data class ExifTime(val dateTime: String, val offset: String, val millis: String)

fun photoFileName(takenAtMs: Long, isPortrait: Boolean, zone: TimeZone = TimeZone.getDefault()): String {
    val version = if (isPortrait) "portrait" else "landscape"
    return "KA_${formatTime("yyyyMMdd_HHmmss_SSS", takenAtMs, zone)}_$version.jpg"
}

fun exifTime(takenAtMs: Long, zone: TimeZone = TimeZone.getDefault()) = ExifTime(
    dateTime = formatTime("yyyy:MM:dd HH:mm:ss", takenAtMs, zone),
    offset = formatTime("XXX", takenAtMs, zone),
    millis = formatTime("SSS", takenAtMs, zone),
)

private fun formatTime(pattern: String, timeMs: Long, zone: TimeZone): String =
    SimpleDateFormat(pattern, Locale.US).apply { timeZone = zone }.format(Date(timeMs))

/** Satu foto di galeri, folder Pictures/DualCam. Kalau melempar, tidak ada file yang tertinggal. */
fun savePhoto(context: Context, bitmap: Bitmap, takenAtMs: Long, isPortrait: Boolean) {
    val resolver = context.contentResolver
    val uri = checkNotNull(
        resolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, photoFileName(takenAtMs, isPortrait))
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, PHOTO_FOLDER)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            },
        )
    ) { "Tidak bisa membuat file" }
    try {
        checkNotNull(resolver.openFileDescriptor(uri, "rw")).use { descriptor ->
            val file = descriptor.fileDescriptor
            FileOutputStream(file).use {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, Config.JPEG_QUALITY, it)) { "Gagal menulis JPEG" }
                // ExifInterface membaca dari posisi sekarang
                Os.lseek(file, 0, OsConstants.SEEK_SET)
                val time = exifTime(takenAtMs)
                ExifInterface(file).apply {
                    setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, time.dateTime)
                    setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, time.offset)
                    setAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, time.millis)
                }.saveAttributes()
            }
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    } catch (e: Throwable) {
        resolver.delete(uri, null, null)
        throw e
    }
}
