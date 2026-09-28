package com.grokplayer.interp.gl

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.view.Surface

internal class EglCore {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private var pbuffer: EGLSurface = EGL14.EGL_NO_SURFACE
    private var window: EGLSurface = EGL14.EGL_NO_SURFACE
    private var current: EGLSurface = EGL14.EGL_NO_SURFACE
    private var released = false

    fun init() {
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (dpy == null || dpy == EGL14.EGL_NO_DISPLAY) error("egl display")
        val version = IntArray(2)
        if (!EGL14.eglInitialize(dpy, version, 0, version, 1)) error("egl init ${hex(EGL14.eglGetError())}")
        display = dpy
        val cfg = chooseConfig(dpy) ?: error("no egl config")
        config = cfg
        context = createContext(dpy, cfg)
        val pbAttrs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
        val pb = EGL14.eglCreatePbufferSurface(dpy, cfg, pbAttrs, 0)
        if (pb == null || pb == EGL14.EGL_NO_SURFACE) error("no pbuffer ${hex(EGL14.eglGetError())}")
        pbuffer = pb
        make(pb)
    }

    fun createWindow(surface: Surface) {
        val dpy = display
        val cfg = config ?: error("no egl config")
        if (dpy == EGL14.EGL_NO_DISPLAY) error("egl display")
        destroyWindow()
        val attrs = intArrayOf(EGL14.EGL_NONE)
        val win = EGL14.eglCreateWindowSurface(dpy, cfg, surface, attrs, 0)
        if (win == null || win == EGL14.EGL_NO_SURFACE) {
            error("window ${hex(EGL14.eglGetError())}")
        }
        window = win
        make(win)
    }

    fun destroyWindow() {
        val win = window
        if (win == EGL14.EGL_NO_SURFACE) return
        if (current == win && pbuffer != EGL14.EGL_NO_SURFACE) {
            make(pbuffer)
        }
        EGL14.eglDestroySurface(display, win)
        window = EGL14.EGL_NO_SURFACE
    }

    val hasWindow: Boolean
        get() = window != EGL14.EGL_NO_SURFACE

    fun queryWidth(): Int = query(EGL14.EGL_WIDTH)

    fun queryHeight(): Int = query(EGL14.EGL_HEIGHT)

    fun swap(): Boolean {
        val win = window
        if (win == EGL14.EGL_NO_SURFACE) return false
        return EGL14.eglSwapBuffers(display, win)
    }

    fun release() {
        if (released) return
        released = true
        val dpy = display
        if (dpy != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                dpy,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_CONTEXT,
            )
            if (window != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(dpy, window)
                window = EGL14.EGL_NO_SURFACE
            }
            if (pbuffer != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(dpy, pbuffer)
                pbuffer = EGL14.EGL_NO_SURFACE
            }
            if (context != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(dpy, context)
                context = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(dpy)
            display = EGL14.EGL_NO_DISPLAY
        }
        current = EGL14.EGL_NO_SURFACE
        config = null
    }

    private fun query(attr: Int): Int {
        val win = window
        if (win == EGL14.EGL_NO_SURFACE) return 0
        val out = IntArray(1)
        return if (EGL14.eglQuerySurface(display, win, attr, out, 0)) out[0] else 0
    }

    private fun make(surface: EGLSurface) {
        if (current == surface) return
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            error("makeCurrent ${hex(EGL14.eglGetError())}")
        }
        current = surface
    }

    private fun createContext(dpy: EGLDisplay, cfg: EGLConfig): EGLContext {
        val minor = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
            EGL_CONTEXT_MINOR_VERSION_KHR, 1,
            EGL14.EGL_NONE,
        )
        val withMinor = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, minor, 0)
        val ctx = if (withMinor == null || withMinor == EGL14.EGL_NO_CONTEXT) {
            val v3 = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, v3, 0)
        } else {
            withMinor
        }
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) {
            error("egl context ${hex(EGL14.eglGetError())}")
        }
        return ctx
    }

    private fun chooseConfig(dpy: EGLDisplay): EGLConfig? {
        val attrs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val ok = EGL14.eglChooseConfig(dpy, attrs, 0, configs, 0, 1, count, 0)
        if (!ok || count[0] <= 0) return null
        return configs[0]
    }

    private companion object {
        const val EGL_CONTEXT_MINOR_VERSION_KHR = 0x30FB

        fun hex(value: Int): String = "0x" + Integer.toHexString(value)
    }
}
