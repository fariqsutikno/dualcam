package com.fariq.dualcam.camera

import com.fariq.dualcam.Config

// Di bawah ini gerak di video sudah patah-patah
private const val AUTO_SLOWEST_FPS = 15

/** Pilihan FPS pengguna; [fixedFps] null berarti Auto. */
data class FpsChoice(val fixedFps: Int? = null) {
    /** Yang dipakai encoder, siaga, bitrate, dan batas shutter manual. */
    val encoderFps: Int get() = fixedFps ?: Config.DEFAULT_FPS

    companion object {
        val AUTO = FpsChoice()
    }
}

/**
 * Rentang AE dari yang dilaporkan HP. Auto melonggarkan batas bawah supaya shutter bisa lebih lama
 * saat gelap. null berarti laju frame dibiarkan diatur kamera.
 */
fun chooseAeFpsRange(choice: FpsChoice, reported: List<IntRange>): IntRange? {
    val slowestFps = if (choice == FpsChoice.AUTO) AUTO_SLOWEST_FPS else choice.encoderFps
    return reported.filter { it.last == choice.encoderFps && it.first >= slowestFps }.minByOrNull { it.first }
}
