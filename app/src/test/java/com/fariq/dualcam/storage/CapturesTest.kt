package com.fariq.dualcam.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class CapturesTest {
    private fun group(vararg files: Pair<String, Long>) =
        groupMoments(files.toList(), name = { it.first }, addedAtSeconds = { it.second }, zone = ZoneOffset.UTC)

    private fun versions(vararg files: Pair<String, Long>) =
        group(*files).map { it.landscape?.first to it.portrait?.first }

    @Test
    fun `terbaru dulu, dua versi satu momen`() = assertEquals(
        listOf("KA_2_landscape.mp4" to "KA_2_portrait.mp4", "KA_1_landscape.jpg" to "KA_1_portrait.jpg"),
        versions(
            "KA_1_portrait.jpg" to 10, "KA_2_portrait.mp4" to 20,
            "KA_1_landscape.jpg" to 10, "KA_2_landscape.mp4" to 20,
        ),
    )

    @Test
    fun `pasangan tetap satu walau detik terbitnya beda`() = assertEquals(
        listOf("KA_1_landscape.mp4" to "KA_1_portrait.mp4", "KA_1_500_landscape.jpg" to null),
        versions("KA_1_landscape.mp4" to 10, "KA_1_500_landscape.jpg" to 10, "KA_1_portrait.mp4" to 11),
    )

    @Test
    fun `foto dan video bernama sama tidak berpasangan`() = assertEquals(
        listOf(null to "KA_1_portrait.mp4", "KA_1_landscape.jpg" to null),
        versions("KA_1_landscape.jpg" to 10, "KA_1_portrait.mp4" to 10),
    )

    @Test
    fun `versi yang tidak ada diganti pasangannya`() {
        val moment = group("KA_1_portrait.jpg" to 10).single()

        assertFalse(moment.hasBothVersions)
        assertEquals("KA_1_portrait.jpg", moment.version(isPortrait = false).first)
    }

    @Test
    fun `waktu jepretan dari nama video dan foto`() = assertEquals(
        listOf(LocalDateTime.of(2027, 1, 2, 4, 39, 20), LocalDateTime.of(2027, 1, 2, 4, 30, 5)),
        group("KA_20270102_043005_landscape.mp4" to 10, "KA_20270102_043920_396_portrait.jpg" to 20)
            .map { it.takenAt },
    )

    @Test
    fun `nama tanpa waktu memakai waktu masuk galeri`() = assertEquals(
        LocalDateTime.of(1970, 1, 1, 0, 1),
        group("lain_landscape.jpg" to 60).single().takenAt,
    )
}
