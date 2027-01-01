package com.fariq.dualcam.record

import java.nio.ByteBuffer
import java.util.Collections
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SECOND_US = 1_000_000L
private const val FRAME_US = 100_000L
private const val FRAMES_PER_GOP = 10

class SampleHoldTest {
    private class FileFake : SampleSink<String> {
        val events: MutableList<Any> = Collections.synchronizedList(mutableListOf<Any>())
        var isBroken = false
        val samples get() = events.filterIsInstance<EncodedSample>()
        fun times(track: Track) = samples.filter { it.track == track }.map { it.timeUs }

        override fun addTrack(track: Track, format: String) {
            events += format
        }

        override fun write(samples: List<EncodedSample>) {
            events.addAll(samples)
        }

        override fun markBroken() {
            isBroken = true
        }
    }

    private val hold = SampleHold<String>(holdUs = 5 * SECOND_US, maxBytes = 10_000)
    private val file = FileFake()

    private fun sample(track: Track, timeUs: Long, bytes: Int = 1, isKeyFrame: Boolean = false) =
        EncodedSample(track, ByteBuffer.allocate(bytes), timeUs, isKeyFrame)

    private fun video(index: Int, bytes: Int = 1) =
        hold.write(sample(Track.VIDEO, index * FRAME_US, bytes, isKeyFrame = index % FRAMES_PER_GOP == 0))

    private fun audio(timeUs: Long) = hold.write(sample(Track.AUDIO, timeUs))

    private fun record(frames: IntRange) = frames.forEach {
        video(it)
        audio(it * FRAME_US + 1)
    }

    @Test
    fun `paling lama lima detik dan mulai di keyframe`() {
        record(0..123)
        hold.attach(file)

        val videoTimes = file.times(Track.VIDEO)
        assertEquals(8 * SECOND_US, videoTimes.first())
        assertEquals(123 * FRAME_US, videoTimes.last())
        assertTrue(file.samples.first().isKeyFrame)
        assertEquals(44, videoTimes.size)
        assertEquals(44, file.times(Track.AUDIO).size)
    }

    @Test
    fun `suara yang lebih tua dari keyframe pertama dibuang, juga yang datang terlambat`() {
        // Encoder suara tertinggal di belakang video
        (0..60).forEach(::video)
        audio(SECOND_US - 1)
        audio(2 * SECOND_US)
        hold.attach(file)
        audio(SECOND_US - 1)

        assertEquals(listOf(2 * SECOND_US), file.times(Track.AUDIO))
    }

    @Test
    fun `yang diserahkan urut menurut waktu`() {
        video(0)
        video(1)
        audio(1)
        hold.attach(file)

        assertEquals(listOf(0L, 1L, FRAME_US), file.samples.map { it.timeUs })
    }

    @Test
    fun `batas byte membuang kelompok tertua sampai keyframe berikutnya`() {
        repeat(30) { video(it, bytes = 500) }
        hold.attach(file)

        assertTrue(file.samples.sumOf { it.data.remaining() } <= 10_000)
        assertTrue(file.samples.first().isKeyFrame)
        assertEquals(29 * FRAME_US, file.times(Track.VIDEO).last())
    }

    @Test
    fun `tanpa video suara tidak menumpuk`() {
        repeat(1_000) { audio(it * FRAME_US) }
        hold.attach(file)

        assertTrue(file.samples.isEmpty())
    }

    @Test
    fun `sisa kelompok yang terbuang tidak memulai file`() {
        video(0)
        audio(20 * SECOND_US)
        video(1)
        hold.attach(file)
        video(2)
        video(10)
        video(11)

        assertEquals(listOf(10 * FRAME_US, 11 * FRAME_US), file.times(Track.VIDEO))
    }

    @Test
    fun `format yang datang sebelum dan sesudah diserahkan sampai lebih dulu daripada sample`() {
        hold.addTrack(Track.VIDEO, "h264")
        video(0)
        hold.attach(file)
        hold.addTrack(Track.AUDIO, "aac")
        audio(1)

        assertEquals("h264", file.events[0])
        assertEquals("aac", file.events[2])
        assertEquals(4, file.events.size)
    }

    @Test
    fun `tanda rusak ikut ke file, sebelum maupun sesudah diserahkan`() {
        hold.markBroken()
        hold.attach(file)
        assertTrue(file.isBroken)

        val later = FileFake()
        SampleHold<String>(SECOND_US, 100).apply {
            attach(later)
            markBroken()
        }
        assertTrue(later.isBroken)
    }

    @Test
    fun `rekaman biasa, penampung kosong meneruskan semuanya`() {
        hold.attach(file)
        audio(0)
        video(0)
        video(1)

        assertEquals(3, file.samples.size)
    }

    @Test
    fun `tidak ada sample hilang atau ganda selagi encoder terus mengirim`() {
        val longHold = SampleHold<String>(holdUs = 1_000 * SECOND_US, maxBytes = Int.MAX_VALUE)
        longHold.write(sample(Track.VIDEO, 0, isKeyFrame = true))
        val count = 20_000
        val encoders = Track.entries.map { track ->
            thread {
                for (i in 1..count) longHold.write(sample(track, i.toLong()))
            }
        }
        longHold.attach(file)
        encoders.forEach { it.join() }

        assertEquals((0L..count).toList(), file.times(Track.VIDEO))
        assertEquals((1L..count).toList(), file.times(Track.AUDIO))
    }
}
