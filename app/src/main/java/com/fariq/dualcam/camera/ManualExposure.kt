package com.fariq.dualcam.camera

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong

const val NANOS_PER_SECOND = 1_000_000_000L
const val TRAIN_SHUTTER_NS = NANOS_PER_SECOND / 500
const val TRAIN_SLOWEST_SHUTTER_NS = NANOS_PER_SECOND / 250

private val STANDARD_ISO = listOf(
    25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500,
    3200, 4000, 5000, 6400, 8000, 10000, 12800, 16000, 20000, 25600, 32000, 40000, 51200, 64000, 80000, 102400,
)
private val STANDARD_SHUTTER_DENOMINATORS = listOf(
    24, 25, 30, 40, 50, 60, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000,
    2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800, 16000, 20000, 25000, 32000,
)
// Dipakai kalau HP tidak melaporkan nilai terukur: wajar untuk ruangan terang atau mendung
private val DEFAULT_EXPOSURE = ManualExposure(iso = 400, shutterNs = NANOS_PER_SECOND / 60)

enum class WhiteBalance { AUTO, SUNNY, CLOUDY, SHADE, INCANDESCENT, FLUORESCENT }

data class ManualExposure(val iso: Int, val shutterNs: Long)

/** Rentang yang dilaporkan HP dengan sensor manual. */
data class ManualRanges(val iso: IntRange, val shutterNs: LongRange)

data class LimitedExposure(val exposure: ManualExposure, val isTooDark: Boolean)

/** false berarti gerak kereta tidak lagi beku, jadi bukan Mode Kereta. */
fun isTrainShutter(exposure: ManualExposure) = exposure.shutterNs <= TRAIN_SLOWEST_SHUTTER_NS

/** Shutter tidak boleh lebih lama dari satu frame. */
fun longestShutterNs(fps: Int) = NANOS_PER_SECOND / fps

fun isoSteps(range: IntRange): List<Int> = STANDARD_ISO.filter { it in range }.ifEmpty { listOf(range.first) }

fun shutterSteps(rangeNs: LongRange, fps: Int): List<Long> = STANDARD_SHUTTER_DENOMINATORS
    .filter { it >= fps }
    .map { NANOS_PER_SECOND / it }
    .filter { it in rangeNs }
    .ifEmpty { listOf(longestShutterNs(fps).coerceIn(rangeNs)) }

// Dibandingkan sebagai perbandingan, karena langkah pencahayaan berlipat, bukan bertambah
fun nearestStepIndex(steps: List<Long>, value: Long): Int =
    steps.indices.minBy { abs(ln(steps[it].toDouble() / value)) }

/**
 * Shutter paling lama [longestNs], dengan ISO dinaikkan supaya pencahayaan [measured] tetap.
 * [LimitedExposure.isTooDark] kalau ISO yang dibutuhkan di atas kemampuan HP.
 */
fun limitShutter(measured: ManualExposure, ranges: ManualRanges, longestNs: Long): LimitedExposure {
    val shutterNs = measured.shutterNs.coerceAtMost(longestNs).coerceIn(ranges.shutterNs)
    val neededIso = (measured.iso.toDouble() * measured.shutterNs / shutterNs).roundToInt()
    return LimitedExposure(
        ManualExposure(neededIso.coerceIn(ranges.iso), shutterNs),
        isTooDark = neededIso > ranges.iso.last,
    )
}

/** 1/500; kalau ISO mentok, dilonggarkan seperlunya sampai [TRAIN_SLOWEST_SHUTTER_NS]. */
fun trainExposure(measured: ManualExposure, ranges: ManualRanges): LimitedExposure {
    val fastest = limitShutter(measured, ranges, TRAIN_SHUTTER_NS)
    if (!fastest.isTooDark) return fastest
    val neededNs = (measured.iso.toDouble() * measured.shutterNs / ranges.iso.last).roundToLong()
    val shutterNs = neededNs.coerceAtMost(TRAIN_SLOWEST_SHUTTER_NS).coerceIn(ranges.shutterNs)
    return LimitedExposure(ManualExposure(ranges.iso.last, shutterNs), isTooDark = neededNs > TRAIN_SLOWEST_SHUTTER_NS)
}

fun startingExposure(measured: ManualExposure?, ranges: ManualRanges, fps: Int): ManualExposure =
    limitShutter(measured ?: DEFAULT_EXPOSURE, ranges, longestShutterNs(fps)).exposure
