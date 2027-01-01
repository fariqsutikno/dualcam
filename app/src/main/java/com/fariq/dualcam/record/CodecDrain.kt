package com.fariq.dualcam.record

import android.media.MediaCodec
import android.media.MediaFormat

/** Ambil hasil encode yang sudah siap dari sebuah MediaCodec. */
fun MediaCodec.drain(
    timeoutUs: Long,
    onFormat: (MediaFormat) -> Unit,
    onSample: (java.nio.ByteBuffer, MediaCodec.BufferInfo) -> Unit,
): Boolean {
    val info = MediaCodec.BufferInfo()
    while (true) {
        val index = dequeueOutputBuffer(info, timeoutUs)
        if (index == MediaCodec.INFO_TRY_AGAIN_LATER) return false
        if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) onFormat(outputFormat)
        if (index < 0) continue
        val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
        if (!isConfig && info.size > 0) onSample(checkNotNull(getOutputBuffer(index)), info)
        releaseOutputBuffer(index, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
    }
}

/** Salinan milik sendiri, supaya buffer codec bisa segera dilepas. */
fun copySample(track: Track, data: java.nio.ByteBuffer, info: MediaCodec.BufferInfo): EncodedSample {
    val source = data.duplicate()
    source.limit(info.offset + info.size).position(info.offset)
    val copy = java.nio.ByteBuffer.allocate(info.size).put(source)
    copy.flip()
    return EncodedSample(
        track, copy, info.presentationTimeUs,
        isKeyFrame = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0,
    )
}
