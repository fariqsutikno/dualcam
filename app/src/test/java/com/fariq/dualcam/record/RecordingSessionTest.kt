package com.fariq.dualcam.record

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordingSessionTest {
    private class ManualExecutor : Executor {
        val queue = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) {
            queue.add(command)
        }
    }

    private val worker = ManualExecutor()
    private val main = ManualExecutor()
    private val failureCallbacks = mutableListOf<(Throwable) -> Unit>()
    private val finished = mutableListOf<Pair<SaveReport?, Throwable?>>()
    private var stopCount = 0
    private var startError: Throwable? = null
    private var report = SaveReport(SaveOutcome.COMPLETE, SaveOutcome.COMPLETE)

    private val session = RecordingSession(
        worker, main,
        startRecording = { onFailure ->
            startError?.let { throw it }
            failureCallbacks += onFailure
            val stop: StopRecording = { stopCount++; report }
            stop
        },
        onStateChanged = {},
        onFinished = { saved, error -> finished += saved to error },
    )

    private fun runAll() {
        while (worker.queue.isNotEmpty() || main.queue.isNotEmpty()) {
            worker.queue.removeFirstOrNull()?.run() ?: main.queue.removeFirst().run()
        }
    }

    private fun startAndRun() {
        session.start()
        runAll()
    }

    @Test
    fun `stop saat bersiap menghentikan rekaman setelah mulai`() {
        session.start()
        session.stop()
        runAll()
        assertEquals(1, stopCount)
        assertEquals(RecordingState.IDLE, session.state)
    }

    @Test
    fun `stop ganda diabaikan`() {
        startAndRun()
        session.stop()
        session.stop()
        runAll()
        assertEquals(1, stopCount)
        assertEquals(1, finished.size)
    }

    @Test
    fun `error beruntun hanya menghentikan sekali`() {
        startAndRun()
        val first = RuntimeException("pertama")
        failureCallbacks[0](first)
        failureCallbacks[0](RuntimeException("kedua"))
        failureCallbacks[0](RuntimeException("ketiga"))
        runAll()
        assertEquals(1, stopCount)
        assertEquals(listOf(report to first), finished)
    }

    @Test
    fun `error saat bersiap menghentikan sekali setelah mulai`() {
        session.start()
        worker.queue.removeFirst().run()
        val error = RuntimeException("dini")
        failureCallbacks[0](error)
        runAll()
        assertEquals(1, stopCount)
        assertEquals(listOf(report to error), finished)
        assertEquals(RecordingState.IDLE, session.state)
    }

    @Test
    fun `gagal mulai bisa dicoba lagi`() {
        val error = RuntimeException("mikrofon")
        startError = error
        session.start()
        session.stop()
        runAll()
        assertEquals(1, finished.size)
        assertNull(finished[0].first)
        assertEquals(error, finished[0].second)
        assertEquals(RecordingState.IDLE, session.state)

        startError = null
        startAndRun()
        assertEquals(RecordingState.RECORDING, session.state)
    }

    @Test
    fun `laporan sebagian diteruskan`() {
        report = SaveReport(SaveOutcome.COMPLETE, SaveOutcome.CUT_SHORT)
        startAndRun()
        session.stop()
        runAll()
        assertEquals(SaveReport(SaveOutcome.COMPLETE, SaveOutcome.CUT_SHORT), finished.single().first)
    }

    @Test
    fun `error dari rekaman lama diabaikan`() {
        startAndRun()
        session.stop()
        runAll()
        startAndRun()
        failureCallbacks[0](RuntimeException("terlambat"))
        runAll()
        assertEquals(RecordingState.RECORDING, session.state)
        assertEquals(1, stopCount)
    }
}
