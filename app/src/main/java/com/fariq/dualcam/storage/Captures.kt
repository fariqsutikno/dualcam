package com.fariq.dualcam.storage

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val LOG_TAG = "Captures"
private val VERSION_SUFFIX = Regex("_(landscape|portrait)")
private const val PORTRAIT_SUFFIX = "_portrait"
private val NAME_TIME = Regex("""^KA_(\d{8}_\d{6})""")
private val NAME_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

data class Capture(val uri: Uri, val mimeType: String, val name: String, val addedAtSeconds: Long) {
    val isVideo get() = mimeType.startsWith("video/")
}

/** Satu jepretan: versi landscape dan portrait-nya. Paling sedikit satu ada. */
data class Moment<T>(val key: String, val takenAt: LocalDateTime, val landscape: T?, val portrait: T?) {
    val hasBothVersions get() = landscape != null && portrait != null

    /** Versi yang diminta, atau pasangannya kalau versi itu tidak ada. */
    fun version(isPortrait: Boolean): T =
        checkNotNull(if (isPortrait) portrait ?: landscape else landscape ?: portrait)
}

data class LastCapture(val capture: Capture, val thumbnail: Bitmap)

/**
 * Foto dan video DualCam yang sudah terbit, per jepretan, terbaru dulu. Jangan dipanggil di thread utama.
 *
 * @return null kalau galeri tidak terbaca; daftar kosong berarti memang belum ada hasil.
 */
fun listMoments(context: Context): List<Moment<Capture>>? = try {
    val captures = queryFolder(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, PHOTO_FOLDER) +
        queryFolder(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, VIDEO_FOLDER)
    groupMoments(captures, Capture::name, Capture::addedAtSeconds)
} catch (e: Exception) {
    Log.w(LOG_TAG, "Daftar hasil tidak terbaca", e)
    null
}

// Kuncinya masih memuat ekstensi, jadi foto dan video tidak pernah berpasangan
fun <T> groupMoments(
    captures: List<T>,
    name: (T) -> String,
    addedAtSeconds: (T) -> Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Moment<T>> =
    captures.groupBy { name(it).replace(VERSION_SUFFIX, "") }
        .entries
        .sortedWith(
            compareByDescending<Map.Entry<String, List<T>>> { pair -> pair.value.maxOf(addedAtSeconds) }
                .thenByDescending { it.key },
        )
        .map { (key, versions) ->
            val (portraits, landscapes) = versions.partition { PORTRAIT_SUFFIX in name(it) }
            val takenAt = parseNameTime(key)
                ?: LocalDateTime.ofInstant(Instant.ofEpochSecond(versions.minOf(addedAtSeconds)), zone)
            Moment(key, takenAt, landscapes.firstOrNull(), portraits.firstOrNull())
        }

private fun parseNameTime(name: String): LocalDateTime? = NAME_TIME.find(name)?.let {
    runCatching { LocalDateTime.parse(it.groupValues[1], NAME_TIME_FORMAT) }.getOrNull()
}

/** Hasil terbaru beserta gambar kecilnya. Jangan dipanggil di thread utama. */
fun findLastCapture(context: Context, thumbnailSizePx: Int): LastCapture? {
    val newest = listMoments(context)?.firstOrNull()?.version(isPortrait = false) ?: return null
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
