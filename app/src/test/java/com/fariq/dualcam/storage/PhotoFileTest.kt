package com.fariq.dualcam.storage

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoFileTest {
    private val jakarta = TimeZone.getTimeZone("Asia/Jakarta")

    // 2027-01-01 14:05:09.007 WIB
    private val takenAtMs = 1_798_787_109_007L

    @Test
    fun `nama sampai milidetik dengan versinya`() {
        assertEquals("KA_20270101_140509_007_landscape.jpg", photoFileName(takenAtMs, isPortrait = false, jakarta))
        assertEquals("KA_20270101_140509_007_portrait.jpg", photoFileName(takenAtMs, isPortrait = true, jakarta))
    }

    @Test
    fun `waktu EXIF memakai jam lokal beserta selisihnya`() =
        assertEquals(ExifTime("2027:01:01 14:05:09", "+07:00", "007"), exifTime(takenAtMs, jakarta))
}
