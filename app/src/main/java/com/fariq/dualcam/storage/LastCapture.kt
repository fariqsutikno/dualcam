package com.fariq.dualcam.storage

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.util.Size

private const val LOG_TAG = "LastCapture"

data class LastCapture(val uri: Uri, val mimeType: String, val addedAtSeconds: Long, val thumbnail: Bitmap)

private data class Published(val uri: Uri, val mimeType: String, val addedAtSeconds: Long)

/** Foto atau video DualCam terbaru yang sudah terbit. Jangan dipanggil di thread utama. */
fun findLastCapture(context: Context, thumbnailSizePx: Int): LastCapture? = try {
    val newest = listOfNotNull(
        findNewest(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, PHOTO_FOLDER),
        findNewest(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, VIDEO_FOLDER),
    ).maxByOrNull { it.addedAtSeconds }
    newest?.let {
        val thumbnail = context.contentResolver.loadThumbnail(it.uri, Size(thumbnailSizePx, thumbnailSizePx), null)
        LastCapture(it.uri, it.mimeType, it.addedAtSeconds, thumbnail)
    }
} catch (e: Exception) {
    Log.w(LOG_TAG, "Hasil terakhir tidak terbaca", e)
    null
}

private fun findNewest(context: Context, collection: Uri, folder: String): Published? {
    val columns = arrayOf(
        MediaStore.MediaColumns._ID, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DATE_ADDED,
    )
    val selection = "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ? AND " +
        "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
    return context.contentResolver.query(
        collection,
        columns,
        selection,
        // MediaStore menyimpan folder dengan garis miring di akhir
        arrayOf(context.packageName, "$folder/"),
        "${MediaStore.MediaColumns.DATE_ADDED} DESC, ${MediaStore.MediaColumns._ID} DESC",
    )?.use {
        if (!it.moveToFirst()) return null
        Published(ContentUris.withAppendedId(collection, it.getLong(0)), it.getString(1), it.getLong(2))
    }
}
