package com.fariq.dualcam.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class CapturesTest {
    private fun order(vararg files: Pair<String, Long>) =
        orderByPair(files.toList(), name = { it.first }, addedAtSeconds = { it.second }).map { it.first }

    @Test
    fun `terbaru dulu, landscape lalu portrait`() = assertEquals(
        listOf("KA_2_landscape.mp4", "KA_2_portrait.mp4", "KA_1_landscape.jpg", "KA_1_portrait.jpg"),
        order(
            "KA_1_portrait.jpg" to 10, "KA_2_portrait.mp4" to 20,
            "KA_1_landscape.jpg" to 10, "KA_2_landscape.mp4" to 20,
        ),
    )

    @Test
    fun `pasangan tetap berdampingan walau detiknya beda dan ada foto di antaranya`() = assertEquals(
        listOf("KA_1_landscape.mp4", "KA_1_portrait.mp4", "KA_1_500_landscape.jpg"),
        order("KA_1_landscape.mp4" to 10, "KA_1_500_landscape.jpg" to 10, "KA_1_portrait.mp4" to 11),
    )

    @Test
    fun `detik sama diurutkan menurut nama, tanpa menyelang pasangan`() = assertEquals(
        listOf(
            "KA_1_200_landscape.jpg", "KA_1_200_portrait.jpg",
            "KA_1_100_landscape.jpg", "KA_1_100_portrait.jpg",
        ),
        order(
            "KA_1_100_portrait.jpg" to 10, "KA_1_200_landscape.jpg" to 10,
            "KA_1_100_landscape.jpg" to 10, "KA_1_200_portrait.jpg" to 10,
        ),
    )
}
