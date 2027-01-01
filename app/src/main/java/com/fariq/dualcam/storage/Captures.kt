package com.fariq.dualcam.storage

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.Size

private const val LOG_TAG = "Captures"
private val VERSION_SUFFIX = Regex("_(landscape|portrait)")

data class Capture(val uri: Uri, val mimeType: String, val name: String, val addedAtSeconds: Long) {
    val isVideo get() = mimeType.startsWith("video/")
}

data class LastCapture(val capture: Capture, val thumbnail: Bitmap)

/**
 * Foto dan video DualCam yang sudah terbit, terbaru dulu. Jangan dipanggil di thread utama.
 *
 * @return null kalau galeri tidak terbaca; daftar kosong berarti memang belum ada hasil.
 */
fun listCaptures(context: Context): List<Capture>? = try {
    val captures = queryFolder(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, PHOTO_FOLDER) +
        queryFolder(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, VIDEO_FOLDER)
    orderByPair(captures, Capture::name, Capture::addedAtSeconds)
} catch (e: Exception) {
    Log.w(LOG_TAG, "Daftar hasil tidak terbaca", e)
    null
}

/** Terbaru dulu; versi landscape dan portrait dari satu jepretan berdampingan. */
fun <T> orderByPair(captures: List<T>, name: (T) -> String, addedAtSeconds: (T) -> Long): List<T> =
    captures.groupBy { name(it).replace(VERSION_SUFFIX, "") }
        .entries
        .sortedWith(
            compareByDescending<Map.Entry<String, List<T>>> { pair -> pair.value.maxOf(addedAtSeconds) }
                .thenByDescending { it.key },
        )
        .flatMap { pair -> pair.value.sortedBy(name) }

/** Hasil terbaru beserta gambar kecilnya. Jangan dipanggil di thread utama. */
fun findLastCapture(context: Context, thumbnailSizePx: Int): LastCapture? {
    val newest = listCaptures(context)?.firstOrNull() ?: return null
    return try {
        val size = Size(thumbnailSizePx, thumbnailSizePx)
        LastCapture(newest, context.contentResolver.loadThumbnail(newest.uri, size, null))
    } catch (e: Exception) {
        Log.w(LOG_TAG, "Gambar kecil hasil terakhir tidak terbaca", e)
        null
    }
}

private fun queryFolder(context: Context, collection: Uri, folder: String): List<Capture> {
    val columns = arrayOf(
        MediaStore.MediaColumns._ID, MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_ADDED,
    )
    val selection = "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ? AND " +
        "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
    // MediaStore menyimpan folder dengan garis miring di akhir
    val selectionArgs = arrayOf(context.packageName, "$folder/")
    val cursor = checkNotNull(
        context.contentResolver.query(collection, columns, selection, selectionArgs, null),
    ) { "Query galeri gagal" }
    return cursor.use {
        generateSequence {
            if (!it.moveToNext()) return@generateSequence null
            val uri = ContentUris.withAppendedId(collection, it.getLong(0))
            Capture(uri, it.getString(1), it.getString(2), it.getLong(3))
        }.toList()
    }
}
