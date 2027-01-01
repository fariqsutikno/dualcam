package com.fariq.dualcam.photo

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoBurstTest {
    private val burst = PhotoBurst()

    @Test
    fun `paling banyak 20 pasang lalu berhenti sendiri`() {
        burst.start()
        repeat(20) { assertEquals(true, burst.claimNext(canQueue = true)) }
        assertEquals(20, burst.takenCount)
        assertEquals(false, burst.claimNext(canQueue = true))
        assertEquals(false, burst.isRunning)
    }

    @Test
    fun `antrean penuh ditunggu tanpa menambah hitungan`() {
        burst.start()
        assertEquals(false, burst.claimNext(canQueue = false))
        assertEquals(0, burst.takenCount)
        assertEquals(true, burst.claimNext(canQueue = true))
    }

    @Test
    fun `setelah dilepas tidak mengambil lagi`() {
        burst.start()
        burst.stop()
        assertEquals(false, burst.claimNext(canQueue = true))
        assertEquals(null, burst.takenCount)
    }
}
