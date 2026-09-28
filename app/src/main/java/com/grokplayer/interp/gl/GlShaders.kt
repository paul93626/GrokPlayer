package com.grokplayer.interp.gl

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLES31

internal object GlShaders {
    fun loadAsset(context: Context, path: String): String {
        return context.assets.open(path).bufferedReader().use { it.readText() }
    }

    fun program(vertSrc: String, fragSrc: String, label: String): Int {
        val program = GLES30.glCreateProgram()
        if (program == 0) error("$label: glCreateProgram")
        val vert = compile(GLES30.GL_VERTEX_SHADER, vertSrc, "$label vert")
        val frag = compile(GLES30.GL_FRAGMENT_SHADER, fragSrc, "$label frag")
        GLES30.glAttachShader(program, vert)
        GLES30.glAttachShader(program, frag)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        val log = GLES30.glGetProgramInfoLog(program)
        GLES30.glDeleteShader(vert)
        GLES30.glDeleteShader(frag)
        if (status[0] == 0) {
            GLES30.glDeleteProgram(program)
            error(compact("$label: $log"))
        }
        return program
    }

    fun compute(src: String, label: String): Int {
        val program = GLES30.glCreateProgram()
        if (program == 0) error("$label: glCreateProgram")
        val shader = compile(GLES31.GL_COMPUTE_SHADER, src, label)
        GLES30.glAttachShader(program, shader)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        val log = GLES30.glGetProgramInfoLog(program)
        GLES30.glDeleteShader(shader)
        if (status[0] == 0) {
            GLES30.glDeleteProgram(program)
            error(compact("$label: $log"))
        }
        return program
    }

    private fun compile(type: Int, src: String, label: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) error("$label: glCreateShader")
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            error(compact("$label: $log"))
        }
        return shader
    }

    private fun compact(text: String): String {
        return text.replace('\n', ' ').replace('\r', ' ').trim()
    }
}
