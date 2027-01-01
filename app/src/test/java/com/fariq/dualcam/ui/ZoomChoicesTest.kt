package com.fariq.dualcam.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomChoicesTest {
    @Test fun `pilihan mengikuti rentang HP`() {
        assertEquals(listOf(1f, 2f, 5f, 10f), zoomChoices(1f..10f))
        assertEquals(listOf(1f, 2f), zoomChoices(1f..4f))
        assertEquals(listOf(0.6f, 1f, 2f, 5f), zoomChoices(0.6f..8f))
    }

    @Test fun `tanpa zoom tidak ada pilihan`() {
        assertEquals(emptyList<Float>(), zoomChoices(1f..1f))
    }

    @Test fun `tombol terpilih adalah yang terdekat di bawah rasio`() {
        val choices = listOf(1f, 2f, 5f)
        assertEquals(0, chosenZoomIndex(choices, 1f))
        assertEquals(1, chosenZoomIndex(choices, 3.4f))
        assertEquals(1, chosenZoomIndex(choices, 1.97f))
        assertEquals(2, chosenZoomIndex(choices, 8f))
    }

    @Test fun `rasio ditulis ringkas`() {
        assertEquals("1", formatZoom(1f))
        assertEquals("3,4", formatZoom(3.4f))
        assertEquals("0,6", formatZoom(0.6f))
    }
}
