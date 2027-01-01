package com.fariq.dualcam.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore

internal val VIDEO_FOLDER = "${Environment.DIRECTORY_MOVIES}/DualCam"

/** Satu file video di galeri, folder Movies/DualCam. */
class VideoFile(private val context: Context, name: String) {
    private val uri: Uri = checkNotNull(
        context.contentResolver.insert(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, VIDEO_FOLDER)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            },
        )
    ) { "Tidak bisa membuat file" }

    val descriptor: ParcelFileDescriptor =
        checkNotNull(context.contentResolver.openFileDescriptor(uri, "rw"))

    /**
     * Tutup file, lalu terbitkan. File tanpa video dihapus; file yang gagal diselesaikan
     * dibaca dulu sebelum diputuskan.
     *
     * @return true kalau video terbit.
     */
    fun finish(hasVideo: Boolean, isFinalized: Boolean): Boolean {
        descriptor.close()
        val action = when {
            !hasVideo -> PendingVideoAction.DELETE
            isFinalized -> PendingVideoAction.PUBLISH
            // Gagal memeriksa tidak boleh menghentikan penutupan file pasangannya
            else -> runCatching { inspectPendingVideo(context, uri) }.getOrDefault(PendingVideoAction.KEEP)
        }
        applyPendingVideoAction(context, uri, action)
        return action == PendingVideoAction.PUBLISH
    }
}

internal fun applyPendingVideoAction(context: Context, uri: Uri, action: PendingVideoAction) {
    when (action) {
        PendingVideoAction.PUBLISH -> {
            val values = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            context.contentResolver.update(uri, values, null, null)
        }
        PendingVideoAction.DELETE -> context.contentResolver.delete(uri, null, null)
        PendingVideoAction.KEEP -> Unit
    }
}
