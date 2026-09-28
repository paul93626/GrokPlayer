package com.grokplayer.interp.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLES31
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import com.grokplayer.domain.InterpolationMode
import com.grokplayer.interp.FrameGeometry
import com.grokplayer.interp.InterpSession
import com.grokplayer.interp.algo.FrameClock
import com.grokplayer.interp.algo.LatencyPolicy
import com.grokplayer.interp.blendProgress
import com.grokplayer.interp.clipReason
import com.grokplayer.interp.motionGrid
import com.grokplayer.interp.quantizeMixT
import com.grokplayer.interp.resolveEffectiveMode
import com.grokplayer.player.AspectLayout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * EGL + GLES path. Every method except the bridge callbacks runs on the
 * "grok-interp" thread. Decoder frames are copied upright into two RGBA
 * textures; MOTION runs a compute-shader block match on a luma pyramid.
 */
internal class GlInterpEngine(
    private val context: Context,
    private val session: InterpSession,
    private val bridge: Bridge,
) {
    interface Bridge {
        fun onDecoderSurfaceReady(surface: Surface)
        fun onPipelineFailed(reason: String)
        fun onPresentation(
            contentFps: Float,
            outputFps: Float,
            displayedFps: Float,
            delayUs: Long,
            renderMode: InterpolationMode,
        )
    }

    private val egl = EglCore()
    private val frameClock = FrameClock()
    private val gaps = ArrayDeque<Long>()
    private val renders = ArrayDeque<Long>()
    /** Swap times of presentations that showed a picture different from the previous one. */
    private val distinctRenders = ArrayDeque<Long>()
    private var latchSerial = 0L
    private var lastShownKey = Long.MIN_VALUE
    private val texMatrix = FloatArray(16)
    private val pending = java.util.concurrent.atomic.AtomicInteger(0)
    private val slots = arrayOf(Slot(), Slot())
    private val luma0 = GpuTex()
    private val luma1 = GpuTex()
    private val mid = GpuTex()

    private var choreographer: Choreographer? = null
    private var framesPosted = false
    private var alive = true
    private var failed = false
    private var released = false
    private var draining = false

    private var surfaceTexture: SurfaceTexture? = null
    private var decoderSurface: Surface? = null
    private var oesTex = 0
    private var fbo = 0
    private var quadVbo = 0
    private var zeroMv = 0
    private var mvRaw = 0
    private var mvSmooth = 0
    private var mvBlocksX = 0
    private var mvBlocksY = 0
    private var checkedTex = 0
    private var maxTexture = 0

    private var copyProg = 0
    private var copyMatrix = -1
    private var copyRotation = -1
    private var warpProg = 0
    private var warpCrop = -1
    private var warpT = -1
    private var warpPath = -1
    private var warpScale = -1
    private var lumaProg = 0
    private var lumaCrop = -1
    private var lumaTexel = -1
    private var lumaFoot = -1
    private var motionProg = 0
    private var smoothProg = 0

    private var newest = 0
    private var hasNewest = false
    private var newestLatchedElapsedMs = 0L
    private var frameW = 0
    private var frameH = 0
    private var appliedBufferW = 0
    private var appliedBufferH = 0
    private var motionDirty = false
    private var mvFresh = false
    private var meScale = 1f
    private var checkedDispatch = false
    private var installedSurface: Surface? = null
    private var lastCountedPairOldPtsUs = Long.MIN_VALUE
    private var lastCountedPairNewPtsUs = Long.MIN_VALUE
    private var lastCountedMix = Int.MIN_VALUE

    private val frameCallback = Choreographer.FrameCallback {
        framesPosted = false
        if (!alive || failed || released) return@FrameCallback
        try {
            drawFrame()
        } catch (t: Throwable) {
            failPipeline(t.message ?: "draw")
        }
        if (alive && !failed && !released && egl.hasWindow) scheduleFrames()
    }

    fun start() {
        if (released) return
        try {
            // THREAD_PRIORITY_VIDEO (-10) is only declared from API 28; the value works everywhere.
            val priority = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Process.THREAD_PRIORITY_VIDEO
            } else {
                THREAD_PRIORITY_VIDEO_COMPAT
            }
            Process.setThreadPriority(priority)
            choreographer = Choreographer.getInstance()
            egl.init()
            loadPrograms()
            createGeometry()
            val surface = createDecoderSurface()
            bridge.onDecoderSurfaceReady(surface)
            installDisplay(session.displaySurface)
        } catch (t: Throwable) {
            Log.e(TAG, "init", t)
            release()
            if (!failed) {
                failed = true
                bridge.onPipelineFailed(clipReason(t.message ?: "egl"))
            }
        }
    }

    fun installDisplay(surface: Surface?) {
        if (!alive || failed || released) return
        if (session.direct) {
            destroyWindow()
            installedSurface = null
            return
        }
        if (surface === installedSurface && (surface == null || egl.hasWindow)) return
        destroyWindow()
        installedSurface = surface
        if (surface == null || !surface.isValid) return
        try {
            egl.createWindow(surface)
            scheduleFrames()
        } catch (t: Throwable) {
            Log.e(TAG, "window", t)
            destroyWindow()
        }
    }

    fun releaseWindowOnly() {
        destroyWindow()
        installedSurface = null
    }

    fun resetIntermediateCounterKey() {
        lastCountedPairOldPtsUs = Long.MIN_VALUE
        lastCountedPairNewPtsUs = Long.MIN_VALUE
        lastCountedMix = Int.MIN_VALUE
    }

    fun resetTiming() {
        frameClock.reset()
        gaps.clear()
        renders.clear()
        distinctRenders.clear()
        lastShownKey = Long.MIN_VALUE
        newestLatchedElapsedMs = 0L
        slots[0].valid = false
        slots[1].valid = false
        slots[0].timestampTrusted = false
        slots[1].timestampTrusted = false
        hasNewest = false
        newest = 0
        mvFresh = false
        motionDirty = false
        resetIntermediateCounterKey()
    }

    fun release() {
        if (released) return
        released = true
        alive = false
        stopFrames()
        try {
            surfaceTexture?.setOnFrameAvailableListener(null)
        } catch (_: Throwable) {
        }
        try {
            decoderSurface?.release()
        } catch (_: Throwable) {
        }
        decoderSurface = null
        try {
            surfaceTexture?.release()
        } catch (_: Throwable) {
        }
        surfaceTexture = null
        try {
            deleteGl()
        } catch (t: Throwable) {
            Log.w(TAG, "deleteGl", t)
        }
        try {
            egl.release()
        } catch (t: Throwable) {
            Log.w(TAG, "egl", t)
        }
    }

    private fun loadPrograms() {
        val copyVert = GlShaders.loadAsset(context, "shaders/oes_copy.vert")
        val copyFrag = GlShaders.loadAsset(context, "shaders/oes_copy.frag")
        val warpVert = GlShaders.loadAsset(context, "shaders/warp.vert")
        val warpFrag = GlShaders.loadAsset(context, "shaders/warp.frag")
        val lumaFrag = GlShaders.loadAsset(context, "shaders/luma.frag")
        copyProg = GlShaders.program(copyVert, copyFrag, "oes_copy")
        warpProg = GlShaders.program(warpVert, warpFrag, "warp")
        lumaProg = GlShaders.program(warpVert, lumaFrag, "luma")
        copyMatrix = GLES30.glGetUniformLocation(copyProg, "uTexMatrix")
        copyRotation = GLES30.glGetUniformLocation(copyProg, "uRotation")
        val copySampler = GLES30.glGetUniformLocation(copyProg, "uTex")
        GLES30.glUseProgram(copyProg)
        GLES30.glUniform1i(copySampler, 0)

        warpCrop = GLES30.glGetUniformLocation(warpProg, "uCrop")
        warpT = GLES30.glGetUniformLocation(warpProg, "uT")
        warpPath = GLES30.glGetUniformLocation(warpProg, "uPath")
        warpScale = GLES30.glGetUniformLocation(warpProg, "uMeScale")
        GLES30.glUseProgram(warpProg)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(warpProg, "uTex0"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(warpProg, "uTex1"), 1)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(warpProg, "uMv"), 2)

        lumaCrop = GLES30.glGetUniformLocation(lumaProg, "uCrop")
        lumaTexel = GLES30.glGetUniformLocation(lumaProg, "uSrcTexel")
        lumaFoot = GLES30.glGetUniformLocation(lumaProg, "uFootprint")
        GLES30.glUseProgram(lumaProg)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(lumaProg, "uTex"), 0)

        if (hasComputeApi()) {
            try {
                val motionSrc = GlShaders.loadAsset(context, "shaders/motion.comp")
                val smoothSrc = GlShaders.loadAsset(context, "shaders/smooth.comp")
                motionProg = GlShaders.compute(motionSrc, "motion.comp")
                smoothProg = GlShaders.compute(smoothSrc, "smooth.comp")
                GLES30.glUseProgram(motionProg)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(motionProg, "uLuma0"), 0)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(motionProg, "uLuma1"), 1)
                session.computeAvailable = true
                session.computeReason = null
            } catch (t: Throwable) {
                Log.e(TAG, "compute shader", t)
                session.computeAvailable = false
                session.computeReason = clipReason(t.message ?: "no compute")
                motionProg = 0
                smoothProg = 0
            }
        } else {
            session.computeAvailable = false
            session.computeReason = "no compute"
        }
    }

    private fun hasComputeApi(): Boolean {
        val major = IntArray(1)
        val minor = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAJOR_VERSION, major, 0)
        GLES30.glGetIntegerv(GLES30.GL_MINOR_VERSION, minor, 0)
        return major[0] > 3 || (major[0] == 3 && minor[0] >= 1)
    }

    private fun createGeometry() {
        val fbos = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        fbo = fbos[0]
        val data = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val bb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        bb.put(data).position(0)
        val vbos = IntArray(1)
        GLES30.glGenBuffers(1, vbos, 0)
        quadVbo = vbos[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, bb, GLES30.GL_STATIC_DRAW)
        val zero = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        zero.put(128.toByte()).put(128.toByte()).put(0).put(255.toByte())
        zero.position(0)
        zeroMv = allocRgba(1, 1, linear = false, pixels = zero)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }

    private fun createDecoderSurface(): Surface {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        oesTex = ids[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES30.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES30.GL_TEXTURE_MIN_FILTER,
            GLES30.GL_LINEAR,
        )
        GLES30.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES30.GL_TEXTURE_MAG_FILTER,
            GLES30.GL_LINEAR,
        )
        GLES30.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES30.GL_TEXTURE_WRAP_S,
            GLES30.GL_CLAMP_TO_EDGE,
        )
        GLES30.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES30.GL_TEXTURE_WRAP_T,
            GLES30.GL_CLAMP_TO_EDGE,
        )
        val texture = SurfaceTexture(oesTex)
        val handler = Handler(Looper.myLooper() ?: error("no looper"))
        texture.setOnFrameAvailableListener({
            pending.incrementAndGet()
            drainFrames()
        }, handler)
        surfaceTexture = texture
        val surface = Surface(texture)
        decoderSurface = surface
        return surface
    }

    private fun drainFrames() {
        if (draining || !alive || released) return
        draining = true
        try {
            while (alive && pending.get() > 0) {
                pending.decrementAndGet()
                if (failed) {
                    try {
                        surfaceTexture?.updateTexImage()
                    } catch (_: Throwable) {
                        pending.set(0)
                        break
                    }
                    continue
                }
                if (!latchOne()) {
                    pending.set(0)
                    break
                }
            }
            if (motionDirty && !failed && motionWanted()) runMotion()
        } catch (t: Throwable) {
            failPipeline(t.message ?: "latch")
        } finally {
            draining = false
        }
    }

    /** Motion estimation is costly compute; skip it unless MOTION will actually render. */
    private fun motionWanted(): Boolean = resolveEffectiveMode(
        requested = session.mode,
        speed = session.speed,
        direct = session.direct,
        glStarted = true,
        computeAvailable = session.computeAvailable,
        thermalCap = session.thermalCap,
    ) == InterpolationMode.MOTION

    private fun latchOne(): Boolean {
        val texture = surfaceTexture ?: return false
        // One read per frame: buffer size, texture size and rotation stay consistent.
        val geometry = session.geometry
        val bw = geometry.bufferW
        val bh = geometry.bufferH
        if (bw > 0 && bh > 0 && (bw != appliedBufferW || bh != appliedBufferH)) {
            texture.setDefaultBufferSize(bw, bh)
            appliedBufferW = bw
            appliedBufferH = bh
        }
        return try {
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
            texture.updateTexImage()
            texture.getTransformMatrix(texMatrix)
            val pts = session.takeFramePts(texture.timestamp)
            if (pts == null) {
                invalidateFramePair()
                if (session.mode != InterpolationMode.OFF && session.speed in 0.9f..1.1f && !session.direct) {
                    session.recordMissedFrame()
                }
            }
            copyExternal(pts, geometry)
            true
        } catch (t: PipelineException) {
            failPipeline(t.message ?: "fbo")
            false
        } catch (t: Throwable) {
            if (failed) throw t
            Log.w(TAG, "updateTexImage", t)
            false
        }
    }

    private fun copyExternal(pts: Long?, geometry: FrameGeometry) {
        val w = geometry.texW
        val h = geometry.texH
        if (w < 2 || h < 2) return
        if (w > maxTextureSize() || h > maxTextureSize()) {
            failPipeline("texture size")
            return
        }
        if (ensureFrameTextures(w, h)) {
            hasNewest = false
            mvFresh = false
            motionDirty = false
        }
        if (pts != null && hasNewest && slots[newest].timestampTrusted) {
            val gap = pts - slots[newest].ptsUs
            if (gap !in 1_000L..500_000L) {
                if (session.mode != InterpolationMode.OFF && session.speed in 0.9f..1.1f && !session.direct) {
                    session.recordMissedFrame()
                }
                invalidateFramePair()
            }
        }
        val dst = if (!hasNewest) 0 else 1 - newest
        val previousPts = if (hasNewest && slots[newest].timestampTrusted) slots[newest].ptsUs else Long.MIN_VALUE
        blitOes(slots[dst].tex, w, h, geometry.rotation)
        slots[dst].ptsUs = pts ?: 0L
        slots[dst].timestampTrusted = pts != null
        slots[dst].valid = true
        slots[dst].serial = ++latchSerial
        if (pts != null && previousPts != Long.MIN_VALUE && pts > previousPts) {
            noteGap(pts - previousPts)
            motionDirty = true
            mvFresh = false
        }
        newest = dst
        hasNewest = true
        newestLatchedElapsedMs = SystemClock.elapsedRealtime()
        if (pts != null) frameClock.push(pts)
    }

    private fun drawFrame() {
        if (!alive || failed || released || !egl.hasWindow) return
        if (session.direct) {
            releaseWindowOnly()
            return
        }
        val fbW = egl.queryWidth()
        val fbH = egl.queryHeight()
        if (fbW <= 0 || fbH <= 0) return
        prepState()
        val effective = resolveEffectiveMode(
            requested = session.mode,
            speed = session.speed,
            direct = false,
            glStarted = true,
            computeAvailable = session.computeAvailable,
            thermalCap = session.thermalCap,
        )
        val haveNewest = hasNewest && slots[newest].valid && slots[newest].tex != 0
        val oldIdx = if (hasNewest) 1 - newest else -1
        val havePair = haveNewest &&
            oldIdx >= 0 &&
            slots[oldIdx].valid &&
            slots[oldIdx].timestampTrusted &&
            slots[newest].timestampTrusted &&
            slots[oldIdx].ptsUs < slots[newest].ptsUs
        val latestGap = if (havePair) slots[newest].ptsUs - slots[oldIdx].ptsUs else 0L
        val delay = LatencyPolicy.delayUsFor(effective, latestGap, session.speed)
        if (effective == InterpolationMode.MOTION && (motionDirty || !mvFresh) && havePair) {
            runMotion()
        }
        val med = medianGap()
        val contentFps = if (med > 0L) 1_000_000f / med.toFloat() else 0f

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, fbW, fbH)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        var intermediate = false
        var renderMode = InterpolationMode.OFF
        var pairOldPtsUs = Long.MIN_VALUE
        var pairNewPtsUs = Long.MIN_VALUE
        var mixKey = Int.MIN_VALUE
        var shownKey = Long.MIN_VALUE
        if (haveNewest) {
            val placeW = if (session.viewW > 0) session.viewW else fbW
            val placeH = if (session.viewH > 0) session.viewH else fbH
            val placement = AspectLayout.place(
                placeW,
                placeH,
                session.layoutW,
                session.layoutH,
                session.aspect,
            )
            val sx = fbW.toFloat() / placeW.toFloat()
            val sy = fbH.toFloat() / placeH.toFloat()
            val vx = (placement.viewportX * sx).roundToInt()
            val vy = (placement.viewportY * sy).roundToInt()
            val vw = (placement.viewportW * sx).roundToInt().coerceAtLeast(1)
            val vh = (placement.viewportH * sy).roundToInt().coerceAtLeast(1)
            val yGl = fbH - vy - vh
            GLES30.glViewport(vx, yGl, vw, vh)

            var path = 0
            var mix = 0f
            var tex0 = slots[newest].tex
            var tex1 = tex0
            if (effective != InterpolationMode.OFF && havePair && latestGap > 0L) {
                val elapsedUs = (SystemClock.elapsedRealtime() - newestLatchedElapsedMs).coerceAtLeast(0L) * 1_000L
                val rawT = blendProgress(elapsedUs, latestGap, session.speed)
                val fps = if (contentFps > 1f) contentFps else 1_000_000f / latestGap.toFloat()
                mix = quantizeMixT(rawT, fps, targetHz())
                path = if (effective == InterpolationMode.MOTION && mvFresh) 2 else 1
                pairOldPtsUs = slots[oldIdx].ptsUs
                pairNewPtsUs = slots[newest].ptsUs
                mixKey = (mix * 1_000_000f).roundToInt()
                intermediate = mix > 0f && mix < 1f
                renderMode = if (path == 2) InterpolationMode.MOTION else InterpolationMode.BLEND
                tex0 = slots[oldIdx].tex
                tex1 = slots[newest].tex
            }
            val glV0 = 1f - placement.cropV1
            val glV1 = 1f - placement.cropV0
            // Identity of the picture this swap shows: a generated mix, the older
            // source frame (t = 0) or the newest one. Repeats of the same key are
            // the panel refreshing, not a new frame.
            shownKey = when {
                intermediate -> (1L shl 62) or (slots[newest].serial shl 21) or (mixKey.toLong() and 0x1FFFFF)
                path != 0 && mix <= 0f && oldIdx >= 0 -> slots[oldIdx].serial
                else -> slots[newest].serial
            }
            GLES30.glUseProgram(warpProg)
            GLES30.glUniform4f(warpCrop, placement.cropU0, glV0, placement.cropU1, glV1)
            GLES30.glUniform1i(warpPath, path)
            GLES30.glUniform1f(warpT, mix)
            GLES30.glUniform1f(warpScale, if (path == 2) meScale else 0f)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex1)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
            val mvTex = if (path == 2 && mvSmooth != 0) mvSmooth else zeroMv
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, mvTex)
            drawQuad()
        }

        val swapped = egl.swap()
        if (!swapped) {
            val err = EGL14.eglGetError()
            if (err == EGL14.EGL_BAD_SURFACE || err == EGL14.EGL_BAD_NATIVE_WINDOW) {
                destroyWindow()
            }
            return
        }
        val output = if (haveNewest) noteOutput(SystemClock.elapsedRealtime()) else 0f
        val displayed = if (haveNewest) noteDistinct(SystemClock.elapsedRealtime(), shownKey) else 0f
        if (
            intermediate &&
            (pairOldPtsUs != lastCountedPairOldPtsUs ||
                pairNewPtsUs != lastCountedPairNewPtsUs ||
                mixKey != lastCountedMix)
        ) {
            session.recordIntermediateFrame()
            lastCountedPairOldPtsUs = pairOldPtsUs
            lastCountedPairNewPtsUs = pairNewPtsUs
            lastCountedMix = mixKey
        }
        bridge.onPresentation(contentFps, output, displayed, delay, renderMode)
    }

    private fun invalidateFramePair() {
        slots[0].valid = false
        slots[0].timestampTrusted = false
        slots[1].valid = false
        slots[1].timestampTrusted = false
        hasNewest = false
        mvFresh = false
        motionDirty = false
        gaps.clear()
        lastCountedPairOldPtsUs = Long.MIN_VALUE
        lastCountedPairNewPtsUs = Long.MIN_VALUE
        lastCountedMix = Int.MIN_VALUE
    }

    private fun runMotion() {
        motionDirty = false
        if (!session.computeAvailable || motionProg == 0 || smoothProg == 0) return
        if (!hasNewest || frameW < 8 || frameH < 8) return
        val oldIdx = 1 - newest
        if (!slots[oldIdx].valid || !slots[newest].valid) return
        val grid = motionGrid(frameW, frameH) ?: return
        buildLuma(slots[oldIdx].tex, luma0, grid)
        buildLuma(slots[newest].tex, luma1, grid)
        ensureMv(grid.meW / 8, grid.meH / 8)
        GLES31.glMemoryBarrier(GLES31.GL_FRAMEBUFFER_BARRIER_BIT)
        if (!dispatchMotion(grid)) return
        dispatchSmooth(grid)
        GLES31.glMemoryBarrier(GLES31.GL_ALL_BARRIER_BITS)
        unbindImages()
        mvFresh = true
        meScale = grid.scale
    }

    private fun buildLuma(src: Int, dst: GpuTex, grid: com.grokplayer.interp.MotionGrid) {
        dst.ensure(grid.meW, grid.meH, linearFilter = false)
        val coverW = grid.cropU1 * frameW
        val coverH = grid.cropV1 * frameH
        val shrink = max(coverW / grid.meW, coverH / grid.meH)
        if (shrink >= 1.9f) {
            val midW = evenAtLeast(grid.meW, (coverW / 2f).toInt())
            val midH = evenAtLeast(grid.meH, (coverH / 2f).toInt())
            if (midW > grid.meW || midH > grid.meH) {
                mid.ensure(midW, midH, linearFilter = true)
                blitLuma(src, frameW, frameH, mid.id, midW, midH, 0f, 0f, grid.cropU1, grid.cropV1)
                blitLuma(mid.id, midW, midH, dst.id, grid.meW, grid.meH, 0f, 0f, 1f, 1f)
                return
            }
        }
        blitLuma(src, frameW, frameH, dst.id, grid.meW, grid.meH, 0f, 0f, grid.cropU1, grid.cropV1)
    }

    private fun dispatchMotion(grid: com.grokplayer.interp.MotionGrid): Boolean {
        GLES30.glUseProgram(motionProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, luma0.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, luma1.id)
        GLES31.glBindImageTexture(0, mvRaw, 0, false, 0, GLES31.GL_WRITE_ONLY, GLES30.GL_RGBA8)
        val groupsX = (grid.meW / 8 + 7) / 8
        val groupsY = (grid.meH / 8 + 7) / 8
        if (!checkedDispatch) {
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {
                // Drop stale errors before the first real dispatch.
            }
        }
        GLES31.glDispatchCompute(groupsX, groupsY, 1)
        GLES31.glMemoryBarrier(GLES31.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT)
        if (!checkedDispatch) {
            checkedDispatch = true
            val err = GLES30.glGetError()
            if (err != GLES30.GL_NO_ERROR) {
                session.computeAvailable = false
                session.computeReason = clipReason("compute 0x${Integer.toHexString(err)}")
                mvFresh = false
                unbindImages()
                return false
            }
        }
        return true
    }

    private fun dispatchSmooth(grid: com.grokplayer.interp.MotionGrid) {
        GLES30.glUseProgram(smoothProg)
        GLES31.glBindImageTexture(0, mvRaw, 0, false, 0, GLES31.GL_READ_ONLY, GLES30.GL_RGBA8)
        GLES31.glBindImageTexture(1, mvSmooth, 0, false, 0, GLES31.GL_WRITE_ONLY, GLES30.GL_RGBA8)
        val groupsX = (grid.meW / 8 + 7) / 8
        val groupsY = (grid.meH / 8 + 7) / 8
        GLES31.glDispatchCompute(groupsX, groupsY, 1)
    }

    private fun unbindImages() {
        GLES31.glBindImageTexture(0, 0, 0, false, 0, GLES31.GL_READ_ONLY, GLES30.GL_RGBA8)
        GLES31.glBindImageTexture(1, 0, 0, false, 0, GLES31.GL_READ_ONLY, GLES30.GL_RGBA8)
    }

    private fun blitOes(dst: Int, w: Int, h: Int, rotation: Int) {
        prepState()
        GLES30.glUseProgram(copyProg)
        GLES30.glUniformMatrix4fv(copyMatrix, 1, false, texMatrix, 0)
        GLES30.glUniform1i(copyRotation, rotation)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        blitTo(dst, w, h)
    }

    private fun blitLuma(
        src: Int,
        srcW: Int,
        srcH: Int,
        dst: Int,
        dstW: Int,
        dstH: Int,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
    ) {
        prepState()
        GLES30.glUseProgram(lumaProg)
        GLES30.glUniform4f(lumaCrop, u0, v0, u1, v1)
        val footX = (((u1 - u0) * srcW) / dstW).coerceAtLeast(1f)
        val footY = (((v1 - v0) * srcH) / dstH).coerceAtLeast(1f)
        GLES30.glUniform2f(lumaTexel, 1f / srcW.toFloat(), 1f / srcH.toFloat())
        GLES30.glUniform2f(lumaFoot, footX, footY)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src)
        blitTo(dst, dstW, dstH)
    }

    private fun blitTo(tex: Int, w: Int, h: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D,
            tex,
            0,
        )
        if (tex != checkedTex) {
            val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                throw PipelineException("fbo $status")
            }
            checkedTex = tex
        }
        GLES30.glViewport(0, 0, w, h)
        drawQuad()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun drawQuad() {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun prepState() {
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glColorMask(true, true, true, true)
    }

    private fun ensureFrameTextures(w: Int, h: Int): Boolean {
        if (frameW == w && frameH == h && slots[0].tex != 0 && slots[1].tex != 0) return false
        deleteTex(slots[0].tex)
        deleteTex(slots[1].tex)
        slots[0].tex = allocRgba(w, h, linear = true, pixels = null)
        slots[1].tex = allocRgba(w, h, linear = true, pixels = null)
        slots[0].valid = false
        slots[1].valid = false
        slots[0].timestampTrusted = false
        slots[1].timestampTrusted = false
        frameW = w
        frameH = h
        checkedTex = 0
        mvFresh = false
        return true
    }

    private fun ensureMv(blocksX: Int, blocksY: Int) {
        if (mvRaw != 0 && mvBlocksX == blocksX && mvBlocksY == blocksY) return
        deleteTex(mvRaw)
        deleteTex(mvSmooth)
        mvRaw = allocStorage(blocksX, blocksY)
        mvSmooth = allocStorage(blocksX, blocksY)
        mvBlocksX = blocksX
        mvBlocksY = blocksY
        mvFresh = false
    }

    private fun allocRgba(w: Int, h: Int, linear: Boolean, pixels: ByteBuffer?): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        val filter = if (linear) GLES30.GL_LINEAR else GLES30.GL_NEAREST
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_BASE_LEVEL, 0)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAX_LEVEL, 0)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            GLES30.GL_RGBA,
            w,
            h,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            pixels,
        )
        return id
    }

    private fun allocStorage(w: Int, h: Int): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, w, h)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_BASE_LEVEL, 0)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAX_LEVEL, 0)
        return id
    }

    private fun maxTextureSize(): Int {
        if (maxTexture > 0) return maxTexture
        val value = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, value, 0)
        maxTexture = value[0].coerceAtLeast(2048)
        return maxTexture
    }

    private fun noteGap(gap: Long) {
        if (gap < 1_000L || gap > 500_000L) return
        gaps.addLast(gap)
        while (gaps.size > 8) gaps.removeFirst()
    }

    private fun medianGap(): Long {
        if (gaps.isEmpty()) return 0L
        val sorted = gaps.sorted()
        return sorted[(sorted.size - 1) / 2]
    }

    /** Rate of successful EGL swaps; intermediateFrameCount tracks actual mixes separately. */
    private fun noteOutput(nowMs: Long): Float {
        renders.addLast(nowMs)
        val cutoff = nowMs - 1_000L
        while (renders.isNotEmpty() && renders.first() < cutoff) renders.removeFirst()
        while (renders.size > 240) renders.removeFirst()
        return renders.size.toFloat()
    }

    /** Distinct pictures presented in the last second: source frames plus generated ones. */
    private fun noteDistinct(nowMs: Long, key: Long): Float {
        if (key != Long.MIN_VALUE && key != lastShownKey) {
            lastShownKey = key
            distinctRenders.addLast(nowMs)
        }
        val cutoff = nowMs - 1_000L
        while (distinctRenders.isNotEmpty() && distinctRenders.first() < cutoff) distinctRenders.removeFirst()
        while (distinctRenders.size > 240) distinctRenders.removeFirst()
        return distinctRenders.size.toFloat()
    }

    private fun targetHz(): Float {
        val requested = session.targetFps
        if (requested > 0) return requested.toFloat()
        val hz = session.refreshHz
        return if (hz.isFinite() && hz > 1f) hz else 60f
    }

    private fun scheduleFrames() {
        if (framesPosted || !alive || failed || released) return
        val callbacks = choreographer ?: return
        framesPosted = true
        callbacks.postFrameCallback(frameCallback)
    }

    private fun stopFrames() {
        framesPosted = false
        choreographer?.removeFrameCallback(frameCallback)
    }

    private fun destroyWindow() {
        stopFrames()
        try {
            egl.destroyWindow()
        } catch (t: Throwable) {
            Log.w(TAG, "destroyWindow", t)
        }
    }

    private fun failPipeline(reason: String) {
        if (failed || released) return
        failed = true
        Log.e(TAG, reason)
        destroyWindow()
        bridge.onPipelineFailed(clipReason(reason))
    }

    private fun deleteGl() {
        if (copyProg != 0) GLES30.glDeleteProgram(copyProg)
        if (warpProg != 0) GLES30.glDeleteProgram(warpProg)
        if (lumaProg != 0) GLES30.glDeleteProgram(lumaProg)
        if (motionProg != 0) GLES30.glDeleteProgram(motionProg)
        if (smoothProg != 0) GLES30.glDeleteProgram(smoothProg)
        copyProg = 0
        warpProg = 0
        lumaProg = 0
        motionProg = 0
        smoothProg = 0
        luma0.delete()
        luma1.delete()
        mid.delete()
        deleteTex(mvRaw)
        deleteTex(mvSmooth)
        deleteTex(zeroMv)
        deleteTex(slots[0].tex)
        deleteTex(slots[1].tex)
        deleteTex(oesTex)
        mvRaw = 0
        mvSmooth = 0
        zeroMv = 0
        slots[0].tex = 0
        slots[1].tex = 0
        oesTex = 0
        if (fbo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
            fbo = 0
        }
        if (quadVbo != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
            quadVbo = 0
        }
    }

    private fun deleteTex(id: Int) {
        if (id == 0) return
        GLES30.glDeleteTextures(1, intArrayOf(id), 0)
    }

    private fun evenAtLeast(minValue: Int, raw: Int): Int {
        val even = raw and 1.inv()
        return max(minValue, even)
    }

    private class Slot {
        var tex: Int = 0
        var ptsUs: Long = 0L
        var valid: Boolean = false
        var timestampTrusted: Boolean = false
        /** Increments per latched decoder frame; identifies the picture held in this slot. */
        var serial: Long = 0L
    }

    private class GpuTex {
        var id: Int = 0
            private set
        private var width = 0
        private var height = 0
        private var linear = false

        fun ensure(w: Int, h: Int, linearFilter: Boolean) {
            if (id != 0 && width == w && height == h && linear == linearFilter) return
            delete()
            id = alloc(w, h, linearFilter)
            width = w
            height = h
            linear = linearFilter
        }

        fun delete() {
            if (id == 0) return
            GLES30.glDeleteTextures(1, intArrayOf(id), 0)
            id = 0
            width = 0
            height = 0
        }

        private fun alloc(w: Int, h: Int, linearFilter: Boolean): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            val created = ids[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, created)
            val filter = if (linearFilter) GLES30.GL_LINEAR else GLES30.GL_NEAREST
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_BASE_LEVEL, 0)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAX_LEVEL, 0)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D,
                0,
                GLES30.GL_RGBA,
                w,
                h,
                0,
                GLES30.GL_RGBA,
                GLES30.GL_UNSIGNED_BYTE,
                null,
            )
            return created
        }
    }

    private class PipelineException(message: String) : RuntimeException(message)

    private companion object {
        const val TAG = "GrokInterp"
        const val THREAD_PRIORITY_VIDEO_COMPAT = -10
    }
}
