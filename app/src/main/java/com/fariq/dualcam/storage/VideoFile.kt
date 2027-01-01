package com.fariq.dualcam.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore

/** Satu file video di galeri, folder Movies/DualCam. */
class VideoFile(private val context: Context, name: String) {
    private val uri: Uri = checkNotNull(
        context.contentResolver.insert(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/DualCam")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            },
        )
    ) { "Tidak bisa membuat file" }

    val descriptor: ParcelFileDescriptor =
        checkNotNull(context.contentResolver.openFileDescriptor(uri, "rw"))

    /** Tutup file; kalau gagal direkam, hapus supaya tidak ada file rusak. */
    fun finish(success: Boolean) {
        descriptor.close()
        if (success) {
            val values = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            context.contentResolver.update(uri, values, null, null)
        } else {
            context.contentResolver.delete(uri, null, null)
        }
    }
}
