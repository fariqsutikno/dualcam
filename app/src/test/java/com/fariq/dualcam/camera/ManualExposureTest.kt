package com.fariq.dualcam.camera

import org.junit.Assert.assertEquals
import org.junit.Test

private const val SECOND = 1_000_000_000L

class ManualExposureTest {
    // Rentang Redmi 13C
    private val ranges = ManualRanges(iso = 100..16000, shutterNs = 100_000L..400_000_000L)

    @Test
    fun `langkah ISO hanya nilai baku di dalam rentang, termasuk rentang ganjil`() {
        assertEquals(listOf(50, 64, 80, 100), isoSteps(50..3200).take(4))
        assertEquals(3200, isoSteps(50..3200).last())
        assertEquals(listOf(125, 160, 200), isoSteps(101..249))
        assertEquals(listOf(110), isoSteps(110..120))
    }

    @Test
    fun `shutter tidak lebih lambat dari satu per fps dan tidak keluar rentang`() {
        val steps = shutterSteps(ranges.shutterNs, fps = 30)
        assertEquals(listOf(SECOND / 30, SECOND / 40, SECOND / 50), steps.take(3))
        assertEquals(SECOND / 10_000, steps.last())
        assertEquals(SECOND / 60, shutterSteps(ranges.shutterNs, fps = 60).first())
        assertEquals(SECOND / 24, shutterSteps(ranges.shutterNs, fps = 24).first())
        assertEquals(listOf(SECOND / 500), shutterSteps(SECOND / 600..SECOND / 450, fps = 30))
    }

    @Test
    fun `langkah terdekat dari nilai terukur`() {
        assertEquals(1, nearestStepIndex(listOf(100L, 200L, 400L), 230L))
        assertEquals(2, nearestStepIndex(listOf(100L, 200L, 400L), 9_000L))
    }

    @Test
    fun `mode kereta mempertahankan pencahayaan terukur di 1 per 500`() {
        val train = limitShutter(ManualExposure(100, SECOND / 50), ranges, TRAIN_SHUTTER_NS)
        assertEquals(LimitedExposure(ManualExposure(1000, SECOND / 500), isTooDark = false), train)
    }

    @Test
    fun `shutter terukur yang lebih cepat tidak diperlambat`() {
        val measured = ManualExposure(200, SECOND / 2000)
        assertEquals(LimitedExposure(measured, isTooDark = false), limitShutter(measured, ranges, TRAIN_SHUTTER_NS))
    }

    @Test
    fun `ISO yang mentok di atas berarti terlalu gelap`() {
        val train = limitShutter(ManualExposure(3200, SECOND / 30), ranges, TRAIN_SHUTTER_NS)
        assertEquals(LimitedExposure(ManualExposure(16000, SECOND / 500), isTooDark = true), train)
    }

    @Test
    fun `mode kereta melonggarkan shutter seperlunya sebelum menyerah di 1 per 250`() {
        // Butuh ISO 20000 di 1/500, jadi cukup 1/400 di ISO tertinggi
        val loosened = trainExposure(ManualExposure(2000, SECOND / 50), ranges)
        assertEquals(LimitedExposure(ManualExposure(16000, SECOND / 400), isTooDark = false), loosened)
        val tooDark = trainExposure(ManualExposure(3200, SECOND / 30), ranges)
        assertEquals(LimitedExposure(ManualExposure(16000, SECOND / 250), isTooDark = true), tooDark)
        val bright = trainExposure(ManualExposure(100, SECOND / 50), ranges)
        assertEquals(ManualExposure(1000, SECOND / 500), bright.exposure)
    }

    @Test
    fun `ISO terukur di bawah rentang dijepit ke bawah tanpa dianggap gelap`() {
        val train = limitShutter(ManualExposure(20, SECOND / 1000), ranges, TRAIN_SHUTTER_NS)
        assertEquals(LimitedExposure(ManualExposure(100, SECOND / 1000), isTooDark = false), train)
    }

    @Test
    fun `manual berawal dari nilai terukur, atau bawaan kalau HP tidak melaporkan`() {
        val measured = ManualExposure(640, SECOND / 100)
        assertEquals(measured, startingExposure(measured, ranges, fps = 30))
        assertEquals(ManualExposure(400, SECOND / 60), startingExposure(null, ranges, fps = 30))
        assertEquals(ManualExposure(800, SECOND / 30), startingExposure(ManualExposure(400, SECOND / 15), ranges, fps = 30))
    }

    @Test
    fun `mode kereta bertahan hanya dengan shutter 1 per 250 atau lebih cepat`() {
        assertEquals(true, isTrainShutter(ManualExposure(100, SECOND / 250)))
        assertEquals(true, isTrainShutter(ManualExposure(100, SECOND / 2000)))
        assertEquals(false, isTrainShutter(ManualExposure(100, SECOND / 200)))
    }
}
