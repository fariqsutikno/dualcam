package com.fariq.dualcam.storage

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import java.nio.ByteBuffer

private const val LOG_TAG = "VideoRecovery"

enum class PendingVideoAction { PUBLISH, DELETE, KEEP }

// Data yang tidak terbaca mungkin masih bisa diperbaiki alat lain, jadi tidak dihapus
fun choosePendingVideoAction(sizeBytes: Long, hasReadableVideo: Boolean): PendingVideoAction = when {
    hasReadableVideo -> PendingVideoAction.PUBLISH
    sizeBytes == 0L -> PendingVideoAction.DELETE
    else -> PendingVideoAction.KEEP
}

/**
 * Terbitkan video yang tertinggal pending karena aplikasi mati saat merekam.
 * Hanya boleh dipanggil saat tidak ada rekaman berjalan.
 *
 * @return jumlah video yang diselamatkan.
 */
fun recoverPendingVideos(context: Context): Int {
    val videos = try {
        findPendingVideos(context)
    } catch (e: Exception) {
        Log.e(LOG_TAG, "Gagal mencari video pending", e)
        return 0
    }
    return videos.count { uri ->
        try {
            val action = inspectPendingVideo(context, uri)
            applyPendingVideoAction(context, uri, action)
            Log.i(LOG_TAG, "$uri: $action")
            action == PendingVideoAction.PUBLISH
        } catch (e: Exception) {
            Log.e(LOG_TAG, "Gagal memulihkan $uri", e)
            false
        }
    }
}

internal fun inspectPendingVideo(context: Context, uri: Uri): PendingVideoAction {
    // Kolom SIZE belum diisi untuk file pending, jadi ukurannya dibaca dari file
    val sizeBytes = checkNotNull(context.contentResolver.openFileDescriptor(uri, "r")).use { it.statSize }
    return choosePendingVideoAction(sizeBytes, hasReadableVideo(context, uri))
}

private fun findPendingVideos(context: Context): List<Uri> {
    var collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    val query = Bundle().apply {
        putString(
            ContentResolver.QUERY_ARG_SQL_SELECTION,
            "${MediaStore.Video.Media.OWNER_PACKAGE_NAME} = ? AND " +
                "${MediaStore.Video.Media.RELATIVE_PATH} = ? AND ${MediaStore.Video.Media.IS_PENDING} = 1",
        )
        // MediaStore menyimpan folder dengan garis miring di akhir
        putStringArray(
            ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
            arrayOf(context.packageName, "$VIDEO_FOLDER/"),
        )
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        query.putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_ONLY)
    } else {
        @Suppress("DEPRECATION")
        collection = MediaStore.setIncludePending(collection)
    }
    val cursor = checkNotNull(
        context.contentResolver.query(collection, arrayOf(MediaStore.Video.Media._ID), query, null),
    )
    return cursor.use {
        generateSequence { if (it.moveToNext()) it.getLong(0) else null }
            .map { id -> ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id) }
            .toList()
    }
}

/** Ada track video dan minimal satu sample bisa dibaca. */
private fun hasReadableVideo(context: Context, uri: Uri): Boolean {
    val extractor = MediaExtractor()
    return try {
        extractor.setDataSource(context, uri, null)
        val videoTrack = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        } ?: return false
        extractor.selectTrack(videoTrack)
        val sampleSize = extractor.sampleSize.toInt()
        sampleSize > 0 && extractor.readSampleData(ByteBuffer.allocate(sampleSize), 0) > 0
    } catch (e: Exception) {
        Log.w(LOG_TAG, "$uri tidak terbaca", e)
        false
    } finally {
        extractor.release()
    }
}
