package com.fariq.dualcam.gl

import android.opengl.GLES11Ext
import android.opengl.GLES20
import com.fariq.dualcam.Crop
import com.fariq.dualcam.HoldOrientation
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Menggambar frame kamera, diputar mengikuti cara HP dipegang dan di-crop ke areanya. */
class CameraShader {
    private val program = link(VERTEX, FRAGMENT)
    private val aPosition = GLES20.glGetAttribLocation(program, "aPosition")
    private val uMatrix = GLES20.glGetUniformLocation(program, "uMatrix")
    private val uCrop = GLES20.glGetUniformLocation(program, "uCrop")
    private val uCropCenter = GLES20.glGetUniformLocation(program, "uCropCenter")
    private val uQuarterTurns = GLES20.glGetUniformLocation(program, "uQuarterTurns")
    private val uVerticalScale = GLES20.glGetUniformLocation(program, "uVerticalScale")

    private val quad: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
        .apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0) }

    val textureId: Int = IntArray(1).also {
        GLES20.glGenTextures(1, it, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, it[0])
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
    }[0]

    /**
     * @param crop bagian sumber yang diambil, di sumbu HP (bukan sumbu hasil).
     * @param isFlipped untuk dibaca balik: glReadPixels mulai dari baris bawah.
     */
    fun draw(
        matrix: FloatArray,
        width: Int,
        height: Int,
        hold: HoldOrientation,
        crop: Crop,
        isFlipped: Boolean = false,
    ) {
        GLES20.glViewport(0, 0, width, height)
        GLES20.glUseProgram(program)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glUniformMatrix4fv(uMatrix, 1, false, matrix, 0)
        GLES20.glUniform2f(uCrop, crop.across, crop.along)
        // uv ke atas, titik tengah crop ke bawah
        GLES20.glUniform2f(uCropCenter, crop.centerX, 1 - crop.centerY)
        GLES20.glUniform1i(uQuarterTurns, hold.viewRotationDegrees / QUARTER_TURN_DEGREES)
        GLES20.glUniform1f(uVerticalScale, if (isFlipped) -1f else 1f)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun link(vertex: String, fragment: String): Int {
        val id = GLES20.glCreateProgram()
        GLES20.glAttachShader(id, compile(GLES20.GL_VERTEX_SHADER, vertex))
        GLES20.glAttachShader(id, compile(GLES20.GL_FRAGMENT_SHADER, fragment))
        GLES20.glLinkProgram(id)
        val status = IntArray(1)
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { GLES20.glGetProgramInfoLog(id) }
        return id
    }

    private fun compile(type: Int, source: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, source)
        GLES20.glCompileShader(id)
        val status = IntArray(1)
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { GLES20.glGetShaderInfoLog(id) }
        return id
    }

    private companion object {
        const val QUARTER_TURN_DEGREES = 90

        const val VERTEX = """
            attribute vec2 aPosition;
            uniform mat4 uMatrix;
            uniform vec2 uCrop;
            uniform vec2 uCropCenter;
            uniform int uQuarterTurns;
            uniform float uVerticalScale;
            varying vec2 vTex;
            void main() {
                gl_Position = vec4(aPosition.x, aPosition.y * uVerticalScale, 0.0, 1.0);
                vec2 uv = aPosition * 0.5 + 0.5;
                vec2 st = uv;
                if (uQuarterTurns == 1) st = vec2(uv.y, 1.0 - uv.x);
                else if (uQuarterTurns == 2) st = 1.0 - uv;
                else if (uQuarterTurns == 3) st = vec2(1.0 - uv.y, uv.x);
                st = uCropCenter + (st - 0.5) * uCrop;
                vTex = (uMatrix * vec4(st, 0.0, 1.0)).xy;
            }
        """
        const val FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTexture;
            varying vec2 vTex;
            void main() { gl_FragColor = texture2D(uTexture, vTex); }
        """
    }
}
