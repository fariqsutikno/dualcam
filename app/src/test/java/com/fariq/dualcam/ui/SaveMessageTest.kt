package com.fariq.dualcam.ui

import com.fariq.dualcam.R
import com.fariq.dualcam.gl.PipelineReleasedException
import com.fariq.dualcam.photo.PhotoReport
import com.fariq.dualcam.record.MicrophoneFailure
import com.fariq.dualcam.record.SaveOutcome.COMPLETE
import com.fariq.dualcam.record.SaveOutcome.CUT_SHORT
import com.fariq.dualcam.record.SaveOutcome.FAILED
import com.fariq.dualcam.record.SaveReport
import com.fariq.dualcam.record.StorageWriteFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SaveMessageTest {
    @Test
    fun `keduanya tersimpan`() =
        assertEquals(R.string.both_saved, chooseSaveMessage(SaveReport(COMPLETE, COMPLETE)))

    @Test
    fun `satu versi hilang`() {
        assertEquals(R.string.only_portrait_saved, chooseSaveMessage(SaveReport(FAILED, COMPLETE)))
        assertEquals(R.string.only_landscape_saved, chooseSaveMessage(SaveReport(COMPLETE, FAILED)))
    }

    @Test
    fun `satu versi terpotong`() {
        assertEquals(R.string.landscape_cut_short, chooseSaveMessage(SaveReport(CUT_SHORT, COMPLETE)))
        assertEquals(R.string.portrait_cut_short, chooseSaveMessage(SaveReport(COMPLETE, CUT_SHORT)))
    }

    @Test
    fun `terpotong tidak pernah disebut tersimpan utuh`() {
        assertEquals(R.string.both_cut_short, chooseSaveMessage(SaveReport(CUT_SHORT, CUT_SHORT)))
        assertEquals(R.string.only_landscape_cut_short, chooseSaveMessage(SaveReport(CUT_SHORT, FAILED)))
        assertEquals(R.string.only_portrait_cut_short, chooseSaveMessage(SaveReport(FAILED, CUT_SHORT)))
    }

    @Test
    fun `tidak ada yang tersimpan`() {
        assertEquals(R.string.recording_not_saved, chooseSaveMessage(SaveReport(FAILED, FAILED)))
        assertEquals(R.string.recording_not_saved, chooseSaveMessage(null))
    }

    @Test
    fun `penyebab yang dikenal disebut`() {
        val bothSaved = SaveReport(COMPLETE, COMPLETE)
        assertEquals(R.string.cause_microphone, chooseCauseMessage(bothSaved, MicrophoneFailure("x")))
        assertEquals(R.string.cause_storage, chooseCauseMessage(bothSaved, StorageWriteFailure(Exception())))
        assertEquals(
            R.string.cause_portrait, chooseCauseMessage(SaveReport(COMPLETE, CUT_SHORT), Exception()),
        )
        assertEquals(R.string.cause_landscape, chooseCauseMessage(SaveReport(FAILED, COMPLETE), Exception()))
        assertEquals(R.string.cause_unknown, chooseCauseMessage(null, Exception()))
    }

    @Test
    fun `tanpa error atau pipeline sudah dilepas tidak ada penyebab`() {
        assertNull(chooseCauseMessage(SaveReport(COMPLETE, COMPLETE), null))
        assertNull(chooseCauseMessage(null, PipelineReleasedException()))
    }

    @Test
    fun `hasil foto disebut per versi`() {
        assertEquals(R.string.photos_saved, choosePhotoMessage(PhotoReport(true, true)))
        assertEquals(R.string.only_landscape_photo_saved, choosePhotoMessage(PhotoReport(true, false)))
        assertEquals(R.string.only_portrait_photo_saved, choosePhotoMessage(PhotoReport(false, true)))
        assertEquals(R.string.photo_not_saved, choosePhotoMessage(PhotoReport(false, false)))
    }
}
