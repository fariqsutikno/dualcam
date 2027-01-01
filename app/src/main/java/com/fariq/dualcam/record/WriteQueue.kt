package com.fariq.dualcam.record

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicReference

/**
 * Menjalankan penulisan satu file berurutan di threadnya sendiri, karena satu penulisan bisa makan
 * lebih dari satu detik dan thread penguras codec yang menunggunya membuat encoder macet.
 */
class WriteQueue(capacity: Int) {
    private val writerThread = Executors.newSingleThreadExecutor()
    private val freeSlots = Semaphore(capacity)
    private val unreportedFailure = AtomicReference<Throwable>()

    /** Menunggu kalau antrean penuh. Melempar kegagalan penulisan sebelumnya. */
    fun post(write: () -> Unit) {
        unreportedFailure.getAndSet(null)?.let { throw it }
        freeSlots.acquireUninterruptibly()
        writerThread.execute {
            try {
                write()
            } catch (e: Throwable) {
                unreportedFailure.compareAndSet(null, e)
            } finally {
                freeSlots.release()
            }
        }
    }

    /** Menjalankan [finalWrite] setelah semua antrean tertulis, lalu mematikan threadnya. */
    fun <T> closeWith(finalWrite: () -> T): T = try {
        writerThread.submit(Callable(finalWrite)).get()
    } finally {
        writerThread.shutdown()
    }
}
