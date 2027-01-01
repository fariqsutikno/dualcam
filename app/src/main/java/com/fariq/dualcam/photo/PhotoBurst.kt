package com.fariq.dualcam.photo

const val MAX_BURST_PAIRS = 20

/** Foto beruntun selama tombol ditahan. */
class PhotoBurst {
    /** Pasang yang sudah diambil; null kalau tidak sedang beruntun. */
    var takenCount: Int? = null
        private set
    val isRunning: Boolean get() = takenCount != null

    fun start() {
        takenCount = 0
    }

    fun stop() {
        takenCount = null
    }

    /**
     * true kalau pasang berikutnya diambil sekarang. Antrean penuh berarti ditunggu; jatah habis
     * berarti beruntunnya selesai.
     */
    fun claimNext(canQueue: Boolean): Boolean {
        val taken = takenCount ?: return false
        if (taken >= MAX_BURST_PAIRS) {
            stop()
            return false
        }
        if (!canQueue) return false
        takenCount = taken + 1
        return true
    }
}
