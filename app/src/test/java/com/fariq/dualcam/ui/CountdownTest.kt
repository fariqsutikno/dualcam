package com.fariq.dualcam.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CountdownTest {
    private val scheduled = mutableListOf<Runnable>()
    private val shown = mutableListOf<Int?>()
    private var doneCount = 0
    private val countdown = Countdown({ task, _ -> scheduled += task }, { scheduled -= it }, { shown += it })

    private fun tick() = scheduled.removeAt(0).run()

    @Test fun `selesai setelah hitungan habis`() {
        countdown.start(Shutter.PHOTO, 3) { doneCount++ }
        repeat(3) { tick() }
        assertEquals(1, doneCount)
        assertEquals(listOf(3, 2, 1, null), shown)
        assertNull(countdown.pending)
    }

    @Test fun `dibatalkan tidak pernah jalan`() {
        countdown.start(Shutter.RECORD, 3) { doneCount++ }
        tick()
        countdown.cancel()
        assertEquals(0, scheduled.size)
        assertEquals(0, doneCount)
        assertNull(countdown.pending)
        assertEquals(listOf(3, 2, null), shown)
    }
}
