package com.fariq.dualcam.gl

import android.opengl.GLES20

/** Menyusun program dari kedua shader; melempar dengan log GL kalau ditolak. */
fun linkProgram(vertex: String, fragment: String): Int {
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
