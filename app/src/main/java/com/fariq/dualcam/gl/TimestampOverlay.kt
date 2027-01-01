package com.fariq.dualcam.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.opengl.GLES20
import android.opengl.GLUtils
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.Stamp
import com.fariq.dualcam.drawStamp
import com.fariq.dualcam.fittedLayout
import com.fariq.dualcam.stampWidthPx
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.ceil

private const val MS_PER_SECOND = 1_000L

/** Menggambar tanggal dan watermark di pojok hasil video. Hanya dipakai di thread render. */
class TimestampOverlay {
    private class Label(val texture: Int) {
        // Tulisan dan detik yang ada di tekstur sekarang
        var content: Pair<Stamp, Long>? = null
        var size = PixelSize(0, 0)
    }

    private val program = linkProgram(VERTEX, FRAGMENT)
    private val aPosition = GLES20.glGetAttribLocation(program, "aPosition")
    private val quad: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
        .apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0) }
    // Per ukuran hasil, karena huruf yang dikecilkan bisa beda antara video landscape dan portrait
    private val labels = mutableMapOf<PixelSize, Label>()

    /** Surface [output] harus sedang aktif. Blending dimatikan lagi supaya gambar kamera tidak terpengaruh. */
    fun draw(output: PixelSize, stamp: Stamp, timeMs: Long) {
        val label = labels.getOrPut(output) { Label(createTexture()) }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, label.texture)
        // Tanpa tanggal tulisannya tidak berubah dari detik ke detik
        val content = stamp to if (stamp.isDated) timeMs / MS_PER_SECOND else 0L
        if (label.content != content) {
            label.size = upload(output, stamp, timeMs)
            label.content = content
        }
        // Gambar setinggi dan selebar tulisannya, menempel di pojok pilihan. Titik nol GL ada di kiri bawah
        val left = if (stamp.corner.isRight) output.width - label.size.width else 0
        val bottom = if (stamp.corner.isBottom) 0 else output.height - label.size.height
        GLES20.glViewport(left, bottom, label.size.width, label.size.height)
        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quad)
        // Piksel dari Canvas sudah dikalikan alpha
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDisableVertexAttribArray(aPosition)
    }

    fun release() {
        val textures = labels.values.map { it.texture }.toIntArray()
        GLES20.glDeleteTextures(textures.size, textures, 0)
        GLES20.glDeleteProgram(program)
        labels.clear()
    }

    // Ukurannya bukan pangkat dua, jadi ES 2 mewajibkan CLAMP_TO_EDGE tanpa mipmap
    private fun createTexture(): Int = IntArray(1).also {
        GLES20.glGenTextures(1, it, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, it[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }[0]

    private fun upload(output: PixelSize, stamp: Stamp, timeMs: Long): PixelSize {
        val lines = stamp.lines(timeMs)
        val layout = fittedLayout(lines, output)
        val size = PixelSize(
            ceil(stampWidthPx(lines, layout)).toInt().coerceAtMost(output.width),
            layout.blockHeightPx(lines.size),
        )
        val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(bitmap).drawStamp(lines, stamp.corner, layout)
            // Buang galat lama supaya pemeriksaan di bawah hanya melihat unggahan ini
            GLES20.glGetError()
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            // Tekstur yang ditolak akan tergambar sebagai kotak hitam
            val error = GLES20.glGetError()
            check(error == GLES20.GL_NO_ERROR) { "Tekstur tulisan ditolak (0x${Integer.toHexString(error)})" }
        } finally {
            bitmap.recycle()
        }
        return size
    }

    private companion object {
        // Baris pertama Bitmap adalah bagian atas, jadi v dibalik
        const val VERTEX = """
            attribute vec2 aPosition;
            varying vec2 vTex;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vTex = vec2(aPosition.x * 0.5 + 0.5, 0.5 - aPosition.y * 0.5);
            }
        """
        const val FRAGMENT = """
            precision mediump float;
            uniform sampler2D uTexture;
            varying vec2 vTex;
            void main() { gl_FragColor = texture2D(uTexture, vTex); }
        """
    }
}
