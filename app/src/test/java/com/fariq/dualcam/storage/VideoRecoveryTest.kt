package com.fariq.dualcam.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoRecoveryTest {
    @Test
    fun `video terbaca diterbitkan`() =
        assertEquals(PendingVideoAction.PUBLISH, choosePendingVideoAction(5_000, hasReadableVideo = true))

    @Test
    fun `file kosong dihapus`() =
        assertEquals(PendingVideoAction.DELETE, choosePendingVideoAction(0, hasReadableVideo = false))

    @Test
    fun `file berisi data tetapi tidak terbaca dipertahankan`() =
        assertEquals(PendingVideoAction.KEEP, choosePendingVideoAction(5_000, hasReadableVideo = false))
}
