package com.fariq.dualcam.record

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WriteQueueTest {
    @Test
    fun `penulisan lambat tidak menahan pengirim sampai antrean penuh, lalu urutannya tetap`() {
        val queue = WriteQueue(capacity = 2)
        val disk = CountDownLatch(1)
        val written = mutableListOf<Int>()
        queue.post { disk.await(); written += 1 }
        queue.post { written += 2 }
        val third = CountDownLatch(1)
        thread { queue.post { written += 3 }; third.countDown() }

        assertFalse(third.await(100, TimeUnit.MILLISECONDS))
        disk.countDown()
        assertTrue(third.await(1, TimeUnit.SECONDS))
        assertEquals(listOf(1, 2, 3), queue.closeWith { written.toList() })
    }

    @Test
    fun `kegagalan menulis dilempar ke pengirim berikutnya, satu kali`() {
        val queue = WriteQueue(capacity = 1)
        queue.post { error("disk penuh") }

        // capacity 1: post kedua baru masuk setelah tugas pertama selesai
        val thrown = runCatching { queue.post {} }.exceptionOrNull()
            ?: runCatching { queue.post {} }.exceptionOrNull()

        assertEquals("disk penuh", thrown?.message)
        queue.post {}
        queue.closeWith {}
    }
}
