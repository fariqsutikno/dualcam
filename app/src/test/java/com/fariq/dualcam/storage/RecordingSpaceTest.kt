package com.fariq.dualcam.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingSpaceTest {
    @Test
    fun `sisa waktu dihitung setelah cadangan`() =
        assertEquals(80, remainingRecordingSeconds(freeBytes = 400_000_000, totalBitrate = 20_000_000))

    @Test
    fun `sisa waktu tidak pernah negatif`() =
        assertEquals(0, remainingRecordingSeconds(freeBytes = 100_000_000, totalBitrate = 20_000_000))
}
