package com.fariq.dualcam.record

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StandbyTest {
    private val workerTasks = ArrayDeque<Runnable>()
    private var delayed: Runnable? = null
    private val log = mutableListOf<String>()
    private var failStandby: (Throwable) -> Unit = {}
    private var startError: Throwable? = null

    private val standby = Standby<String, String>(
        worker = Executor { workerTasks.addLast(it) },
        main = Executor { it.run() },
        schedule = { task, _ -> delayed = task },
        unschedule = { if (delayed === it) delayed = null },
        startRecorder = { target, _, onFailure ->
            startError?.let { throw it }
            failStandby = onFailure
            log += "start $target"
            target
        },
        stopRecorder = { log += "stop $it" },
        onRunningChanged = { log += if (it) "running" else "idle" },
        onFailure = { log += "failed" },
    )

    private fun runWorker() {
        while (workerTasks.isNotEmpty()) workerTasks.removeFirst().run()
    }

    private fun settle() {
        delayed?.also { delayed = null }?.run()
        runWorker()
    }

    @Test
    fun `mulai setelah tenang`() {
        standby.update("a")
        assertEquals(emptyList<String>(), log)

        settle()

        assertEquals(listOf("start a", "running"), log)
    }

    @Test
    fun `target yang berubah sebelum tenang hanya memulai yang terakhir`() {
        standby.update("a")
        standby.update("b")
        settle()

        assertEquals(listOf("start b", "running"), log)
    }

    @Test
    fun `target sama tidak mengulang`() {
        standby.update("a")
        settle()
        standby.update("a")
        settle()

        assertEquals(listOf("start a", "running"), log)
    }

    @Test
    fun `tidak diinginkan lagi dibuang`() {
        standby.update("a")
        settle()
        standby.update(null)
        settle()

        assertEquals(listOf("start a", "running", "idle", "stop a"), log)
    }

    @Test
    fun `REKAM mengambil yang siap beserta jamnya, dan tidak dibuang`() {
        standby.update("a")
        settle()

        assertNotNull(standby.handOver())
        standby.update(null)

        assertEquals("a", standby.take())
        assertEquals(listOf("start a", "running", "idle"), log)
    }

    @Test
    fun `REKAM saat masih menunggu tenang tidak menunggu`() {
        standby.update("a")

        assertNull(standby.handOver())
        settle()

        assertNull(standby.take())
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun `REKAM saat mulai masih di worker menunggu langkah itu saja`() {
        standby.update("a")
        delayed?.run()

        assertNotNull(standby.handOver())
        runWorker()

        assertEquals("a", standby.take())
        assertEquals(listOf("start a"), log)
    }

    @Test
    fun `gagal diberitahukan sekali dan baru dicoba lagi setelah dibuka lagi`() {
        standby.update("a")
        settle()
        failStandby(IllegalStateException())
        runWorker()
        standby.update("a")
        settle()

        assertEquals(listOf("start a", "running", "idle", "failed", "stop a"), log)

        standby.retry()
        standby.update("a")
        startError = IllegalStateException()
        settle()

        assertEquals(1, log.count { it == "failed" })
        assertNull(standby.handOver())
    }

    @Test
    fun `gagal dari siaga yang sudah dibuang diabaikan`() {
        standby.update("a")
        settle()
        standby.update("b")
        failStandby(IllegalStateException())
        settle()

        assertEquals(listOf("start a", "running", "idle", "stop a", "start b", "running"), log)
    }
}
