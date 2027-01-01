package com.fariq.dualcam.ui

import androidx.annotation.StringRes
import com.fariq.dualcam.R
import com.fariq.dualcam.gl.PipelineReleasedException
import com.fariq.dualcam.photo.PhotoReport
import com.fariq.dualcam.record.MicrophoneFailure
import com.fariq.dualcam.record.SaveOutcome.COMPLETE
import com.fariq.dualcam.record.SaveOutcome.CUT_SHORT
import com.fariq.dualcam.record.SaveOutcome.FAILED
import com.fariq.dualcam.record.SaveReport
import com.fariq.dualcam.record.StorageWriteFailure

/** Laporan null berarti gagal sebelum rekaman dimulai. */
@StringRes
fun chooseSaveMessage(report: SaveReport?): Int = when (report?.landscape ?: FAILED) {
    COMPLETE -> when (checkNotNull(report).portrait) {
        COMPLETE -> R.string.both_saved
        CUT_SHORT -> R.string.portrait_cut_short
        FAILED -> R.string.only_landscape_saved
    }
    CUT_SHORT -> when (checkNotNull(report).portrait) {
        COMPLETE -> R.string.landscape_cut_short
        CUT_SHORT -> R.string.both_cut_short
        FAILED -> R.string.only_landscape_cut_short
    }
    FAILED -> when (report?.portrait ?: FAILED) {
        COMPLETE -> R.string.only_portrait_saved
        CUT_SHORT -> R.string.only_portrait_cut_short
        FAILED -> R.string.recording_not_saved
    }
}

/** @return null kalau tidak ada penyebab yang perlu ditampilkan. */
@StringRes
fun chooseCauseMessage(report: SaveReport?, error: Throwable?): Int? {
    val isLandscapeWhole = report?.landscape == COMPLETE
    val isPortraitWhole = report?.portrait == COMPLETE
    return when {
        // Pengguna sendiri yang meninggalkan aplikasi; bukan kesalahan
        error == null || error is PipelineReleasedException -> null
        error is MicrophoneFailure -> R.string.cause_microphone
        error is StorageWriteFailure -> R.string.cause_storage
        isLandscapeWhole && !isPortraitWhole -> R.string.cause_portrait
        isPortraitWhole && !isLandscapeWhole -> R.string.cause_landscape
        else -> R.string.cause_unknown
    }
}

@StringRes
fun choosePhotoMessage(report: PhotoReport): Int = when {
    report.isLandscapeSaved && report.isPortraitSaved -> R.string.photos_saved
    report.isLandscapeSaved -> R.string.only_landscape_photo_saved
    report.isPortraitSaved -> R.string.only_portrait_photo_saved
    else -> R.string.photo_not_saved
}
