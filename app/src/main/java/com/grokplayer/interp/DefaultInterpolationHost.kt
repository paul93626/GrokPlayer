package com.grokplayer.interp

import java.util.concurrent.Executors
import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import com.grokplayer.domain.AspectMode
import com.grokplayer.domain.AudioLatencySink
import com.grokplayer.domain.InterpolationMode
import com.grokplayer.interp.gl.GlInterpEngine
import java.util.ArrayDeque
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/**
 * GLES frame interpolator. ExoPlayer draws into an OES surface owned by the
 * "grok-interp" thread. The display surface is an EGL window while interpolation
 * is on; with it off, and on the HDR and GLES-init fallbacks, ExoPlayer draws to
 * the display directly so the system compositor scales the picture.
 */
@UnstableApi
class DefaultInterpolationHost(
    private val context: Context,
    private val latencySink: AudioLatencySink,
) : InterpolationHost {
    private val statsFlow = MutableStateFlow(InterpStats())
    override val stats: StateFlow<InterpStats> = statsFlow

    private val mainHandler = Handler(Looper.getMainLooper())
    private val session = InterpSession()

    @Volatile private var player: ExoPlayer? = null
    @Volatile private var displaySurface: Surface? = null
    @Volatile private var decoderSurface: Surface? = null
    @Volatile private var glThread: HandlerThread? = null
    @Volatile private var glHandler: Handler? = null
    @Volatile private var engine: GlInterpEngine? = null
    @Volatile private var engineToken: Int = 0
    private var glRetiring = false
    @Volatile private var glStarted: Boolean = false
    @Volatile private var direct: Boolean = false
    @Volatile private var directReason: String? = null
    @Volatile private var released: Boolean = false
    @Volatile private var contentFps: Float = 0f
    @Volatile private var outputFps: Float = 0f
    @Volatile private var displayedFps: Float = 0f
    @Volatile private var renderMode: InterpolationMode = InterpolationMode.OFF
    private var declaredFps: Float = 0f
    private var lastSourcePtsUs: Long = Long.MIN_VALUE
    private val sourceGaps = ArrayDeque<Long>()
    @Volatile private var appliedDelayUs: Long = Long.MIN_VALUE

    private var positionClock = false
    private var tearingDown = false
    private var awaitingFirstFrameReset = false
    private var refreshTick = 0
    private var geometryW = 0
    private var geometryH = 0
    private var geometryRotation = Int.MIN_VALUE
    private var geometryRatio = Float.NaN

    /** PowerManager.OnThermalStatusChangedListener on API 29+, kept untyped for API 26. */
    private var thermalListener: Any? = null

    init {
        registerThermalListener()
    }

    private val mainFrame: Choreographer.FrameCallback = Choreographer.FrameCallback {
        if (!positionClock) return@FrameCallback
        pollPlayer()
        if (positionClock) Choreographer.getInstance().postFrameCallback(mainFrame)
    }

    private val playerListener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            awaitingFirstFrameReset = true
            dropFramePair()
        }

        override fun onRenderedFirstFrame() {
            if (!awaitingFirstFrameReset) return
            awaitingFirstFrameReset = false
            dropFramePair()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width <= 0 || videoSize.height <= 0) return
            // Media3 applies container rotation before this size is reported.
            applyGeometry(videoSize.width, videoSize.height, 0, videoSize.pixelWidthHeightRatio)
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            session.speed = playbackParameters.speed
            if (session.mode == InterpolationMode.OFF || playbackParameters.speed !in 0.9f..1.1f || direct) {
                setDelayUs(0L)
            }
            publish()
        }
    }

    private val metadataListener = VideoFrameMetadataListener { presentationTimeUs, releaseTimeNs, format, _: MediaFormat? ->
        if (geometryW == 0 && format.width > 0 && format.height > 0) {
            val rotation = normalizeRotation(format.rotationDegrees)
            val uprightW = if (rotation == 90 || rotation == 270) format.height else format.width
            val uprightH = if (rotation == 90 || rotation == 270) format.width else format.height
            applyGeometry(uprightW, uprightH, 0, format.pixelWidthHeightRatio)
        }
        session.addFrameMetadata(releaseTimeNs, presentationTimeUs)
        noteSourceFrame(presentationTimeUs, format)
    }

    private fun noteSourceFrame(ptsUs: Long, format: Format) {
        val listed = format.frameRate
        if (listed.isFinite() && listed > 1f && listed < 1000f) declaredFps = listed
        if (ptsUs > 0L && lastSourcePtsUs > 0L && ptsUs > lastSourcePtsUs) {
            val gap = ptsUs - lastSourcePtsUs
            if (gap in 1_000L..500_000L) {
                sourceGaps.addLast(gap)
                while (sourceGaps.size > 12) sourceGaps.removeFirst()
            }
        }
        if (ptsUs > 0L) lastSourcePtsUs = ptsUs
        val measured = medianGap(sourceGaps)
        val measuredFps = if (measured > 0L) 1_000_000f / measured.toFloat() else 0f
        val source = when {
            measuredFps > 1f -> measuredFps
            declaredFps > 1f -> declaredFps
            else -> contentFps
        }
        if (source > 1f) contentFps = source
        publish()
    }

    private fun medianGap(values: ArrayDeque<Long>): Long {
        if (values.isEmpty()) return 0L
        val sorted = values.sorted()
        return sorted[(sorted.size - 1) / 2]
    }

    override fun attach(player: ExoPlayer) {
        if (released) return
        if (this.player === player) {
            bindOutput()
            return
        }
        detach()
        if (released) return
        this.player = player
        direct = false
        session.direct = false
        directReason = null
        player.addListener(playerListener)
        player.setVideoFrameMetadataListener(metadataListener)
        startPositionClock()
        ensureGl()
        syncPassthrough()
        val format = player.videoFormat
        if (format != null && format.width > 0 && format.height > 0) {
            val rotation = normalizeRotation(format.rotationDegrees)
            val uprightW = if (rotation == 90 || rotation == 270) format.height else format.width
            val uprightH = if (rotation == 90 || rotation == 270) format.width else format.height
            applyGeometry(uprightW, uprightH, 0, format.pixelWidthHeightRatio)
        }
        publish()
    }

    override fun detach() {
        if (tearingDown) return
        tearingDown = true
        try {
            val bound = player
            player = null
            stopPositionClock()
            if (bound != null) {
                runCatching { bound.clearVideoFrameMetadataListener(metadataListener) }
                runCatching { bound.removeListener(playerListener) }
                runCatching { bound.clearVideoSurface() }
            }
            shutdownGl()
            decoderSurface = null
            glStarted = false
            direct = false
            session.direct = false
            directReason = null
            session.resetPlaybackSegment()
            renderMode = InterpolationMode.OFF
            contentFps = 0f
            outputFps = 0f
            displayedFps = 0f
            setDelayUs(0L)
            publish()
        } finally {
            tearingDown = false
        }
    }

    override fun setDisplaySurface(surface: Surface?) {
        displaySurface = surface
        session.displaySurface = surface
        applyPanelRate(surface)
        if (released) return
        val handler = glHandler
        if (direct || handler == null) {
            if (direct) bindDisplayToPlayer()
            return
        }
        handler.post {
            try {
                engine?.installDisplay(surface)
            } catch (t: Throwable) {
                Log.e(TAG, "display", t)
            }
        }
    }

    override fun setDisplaySize(width: Int, height: Int) {
        session.viewW = width.coerceAtLeast(0)
        session.viewH = height.coerceAtLeast(0)
    }

    override fun setVideoSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        session.layoutW = width
        session.layoutH = height
        val geometry = session.geometry
        if (geometry.texW <= 0 || geometry.texH <= 0) {
            session.geometry = FrameGeometry.of(width, height, 0)
        }
    }

    override fun setAspectMode(mode: AspectMode) {
        session.aspect = mode
    }

    override fun setMode(mode: InterpolationMode) {
        if (mode != session.mode) {
            session.clearFrameCounters()
            glHandler?.post { engine?.resetIntermediateCounterKey() }
        }
        session.mode = mode
        if (mode == InterpolationMode.OFF) {
            session.clearInterpolationCounts()
            renderMode = InterpolationMode.OFF
            outputFps = 0f
            displayedFps = 0f
        }
        if (mode == InterpolationMode.OFF || session.speed !in 0.9f..1.1f || direct) {
            setDelayUs(0L)
        }
        applyPanelRate(displaySurface)
        syncPassthrough()
        publish()
    }

    /**
     * With interpolation off the GL copy only costs quality (bilinear scaling without
     * mipmaps, 8-bit intermediate), so hand the display straight to the decoder.
     * HDR always goes direct: the RGBA8 GL path would tone-clip it. GL failures keep
     * their own reason and are never undone here.
     */
    private fun syncPassthrough() {
        val bound = player ?: return
        if (released) return
        val want = when {
            ColorInfo.isTransferHdr(bound.videoFormat?.colorInfo) -> HDR_REASON
            session.mode == InterpolationMode.OFF -> PASSTHROUGH_REASON
            else -> null
        }
        val ours = directReason == PASSTHROUGH_REASON || directReason == HDR_REASON
        when {
            direct && !ours -> Unit
            want != null && !direct -> enterDirect(want)
            want != null && directReason != want -> { directReason = want; publish() }
            want == null && direct -> exitDirect()
        }
    }

    override fun setTargetFps(fps: Int) {
        session.targetFps = fps.coerceAtLeast(0)
    }

    override fun setPlaybackSpeed(speed: Float) {
        session.speed = speed
        if (session.mode == InterpolationMode.OFF || speed !in 0.9f..1.1f || direct) {
            setDelayUs(0L)
        }
        publish()
    }

    override fun release() {
        if (released) return
        released = true
        unregisterThermalListener()
        detach()
    }

    private fun registerThermalListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val power = context.getSystemService(PowerManager::class.java) ?: return
        val listener = PowerManager.OnThermalStatusChangedListener { status -> onThermalStatus(status) }
        runCatching {
            power.addThermalStatusListener(context.mainExecutor, listener)
            thermalListener = listener
            onThermalStatus(power.currentThermalStatus)
        }.onFailure { Log.w(TAG, "thermal listener", it) }
    }

    private fun unregisterThermalListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val listener = thermalListener as? PowerManager.OnThermalStatusChangedListener ?: return
        thermalListener = null
        val power = context.getSystemService(PowerManager::class.java) ?: return
        runCatching { power.removeThermalStatusListener(listener) }
    }

    private fun onThermalStatus(status: Int) {
        val cap = thermalCapFor(status)
        if (cap == session.thermalCap) return
        session.thermalCap = cap
        Log.i(TAG, "thermal status $status caps interpolation at $cap")
        publish()
    }

    private fun ensureGl() {
        if (glThread != null || released || glRetiring) return
        val token = ++engineToken
        val thread = HandlerThread("grok-interp")
        thread.start()
        val handler = Handler(thread.looper)
        val created = GlInterpEngine(context, session, EngineBridge(token))
        engine = created
        glThread = thread
        glHandler = handler
        handler.post {
            try {
                created.start()
            } catch (t: Throwable) {
                Log.e(TAG, "start", t)
            }
        }
    }

    private fun shutdownGl() {
        val thread = glThread ?: return
        glRetiring = true
        val handler = glHandler
        val created = engine
        engineToken++
        glThread = null
        glHandler = null
        engine = null
        glStarted = false
        if (handler != null && created != null) {
            try {
                handler.post {
                    try {
                        created.release()
                    } catch (t: Throwable) {
                        Log.e(TAG, "release", t)
                    } finally {
                        thread.looper.quitSafely()
                        mainHandler.post {
                            glRetiring = false
                            if (!released && player != null) {
                                session.resetPlaybackSegment()
                                ensureGl()
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "quit", t)
                thread.quitSafely()
            }
        } else {
            thread.quitSafely()
            glRetiring = false
        }
        // Never block the UI on a driver teardown. The GL thread still owns release/quit.
        glReaper.execute {
            try {
                thread.join(3_000)
                if (thread.isAlive) Log.w(TAG, "GL teardown still pending after 3 seconds")
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    private fun pollPlayer() {
        val bound = player ?: return
        syncPassthrough()
        session.positionUs = bound.currentPosition * 1_000L
        if (refreshTick++ % 60 == 0) session.refreshHz = readRefresh()
        val format = bound.videoFormat ?: return
        if (geometryW == 0 && format.width > 0 && format.height > 0) {
            val rotation = normalizeRotation(format.rotationDegrees)
            val uprightW = if (rotation == 90 || rotation == 270) format.height else format.width
            val uprightH = if (rotation == 90 || rotation == 270) format.width else format.height
            applyGeometry(uprightW, uprightH, 0, format.pixelWidthHeightRatio)
        }
    }

    private fun applyPanelRate(surface: Surface?) {
        if (surface == null || !surface.isValid) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val hz = readRefresh().coerceIn(30f, 240f)
        val target = if (session.mode == InterpolationMode.OFF) 0f else hz
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                surface.setFrameRate(
                    target,
                    Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                    Surface.CHANGE_FRAME_RATE_ALWAYS,
                )
            } else {
                surface.setFrameRate(target, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
            }
        }
    }

    private fun applyGeometry(codedW: Int, codedH: Int, rotationDeg: Int, pixelRatio: Float) {
        if (codedW <= 0 || codedH <= 0) return
        val rotation = normalizeRotation(rotationDeg)
        val ratio = if (pixelRatio.isFinite() && pixelRatio > 0f) pixelRatio else 1f
        if (
            codedW == geometryW &&
            codedH == geometryH &&
            rotation == geometryRotation &&
            ratio == geometryRatio
        ) {
            return
        }
        geometryW = codedW
        geometryH = codedH
        geometryRotation = rotation
        geometryRatio = ratio
        session.geometry = FrameGeometry.of(codedW, codedH, rotation)
        var displayW = (codedW * ratio).roundToInt().coerceAtLeast(1)
        var displayH = codedH
        if (rotation == 90 || rotation == 270) {
            val swapped = displayW
            displayW = displayH
            displayH = swapped
        }
        session.layoutW = displayW
        session.layoutH = displayH
    }

    private fun dropFramePair() {
        lastSourcePtsUs = Long.MIN_VALUE
        sourceGaps.clear()
        session.resetPlaybackSegment()
        renderMode = InterpolationMode.OFF
        outputFps = 0f
        displayedFps = 0f
        glHandler?.post {
            try {
                engine?.resetTiming()
            } catch (t: Throwable) {
                Log.w(TAG, "reset", t)
            }
        }
    }

    private fun enterDirect(reason: String) {
        direct = true
        session.direct = true
        session.clearPendingFrames()
        session.clearInterpolationCounts()
        renderMode = InterpolationMode.OFF
        outputFps = 0f
        displayedFps = 0f
        directReason = clipReason(reason)
        setDelayUs(0L)
        val handler = glHandler
        if (handler == null) {
            bindDisplayToPlayer()
        } else {
            handler.post {
                try {
                    engine?.releaseWindowOnly()
                } catch (t: Throwable) {
                    Log.w(TAG, "window", t)
                }
                mainHandler.post {
                    if (direct && !released) bindDisplayToPlayer()
                }
            }
        }
        publish()
    }

    private fun exitDirect() {
        val surface = decoderSurface ?: return
        if (!glStarted || released) return
        direct = false
        session.direct = false
        session.clearPendingFrames()
        directReason = null
        val bound = player
        if (bound != null) {
            runCatching { bound.setVideoSurface(surface) }
        }
        val display = displaySurface
        glHandler?.post {
            try {
                engine?.installDisplay(display)
            } catch (t: Throwable) {
                Log.w(TAG, "display", t)
            }
        }
        publish()
    }

    private fun bindOutput() {
        if (direct || !glStarted || decoderSurface == null) {
            bindDisplayToPlayer()
        } else {
            val surface = decoderSurface ?: return
            val bound = player ?: return
            runCatching { bound.setVideoSurface(surface) }
        }
    }

    private fun bindDisplayToPlayer() {
        val bound = player ?: return
        val display = displaySurface
        runCatching {
            if (display != null && display.isValid) {
                bound.setVideoSurface(display)
            } else {
                bound.clearVideoSurface()
            }
        }
    }

    private fun startPositionClock() {
        if (positionClock) return
        positionClock = true
        onMain {
            if (!positionClock) return@onMain
            session.refreshHz = readRefresh()
            Choreographer.getInstance().postFrameCallback(mainFrame)
        }
    }

    private fun stopPositionClock() {
        positionClock = false
        onMain { Choreographer.getInstance().removeFrameCallback(mainFrame) }
    }

    private fun readRefresh(): Float {
        val manager = context.getSystemService(DisplayManager::class.java) ?: return 60f
        val display = manager.getDisplay(Display.DEFAULT_DISPLAY) ?: return 60f
        val hz = display.refreshRate
        return if (hz.isFinite() && hz > 1f) hz else 60f
    }

    private fun setDelayUs(delayUs: Long) {
        if (delayUs == appliedDelayUs) return
        appliedDelayUs = delayUs
        val apply = Runnable {
            if (appliedDelayUs == delayUs) latencySink.setDelayUs(delayUs)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) apply.run() else mainHandler.post(apply)
    }

    private fun publish() {
        val requested = session.mode
        val effective = resolveEffectiveMode(
            requested = requested,
            speed = session.speed,
            direct = direct,
            glStarted = glStarted,
            computeAvailable = session.computeAvailable,
            thermalCap = session.thermalCap,
        )
        val reason = resolveFallbackReason(
            requested = requested,
            direct = direct,
            directReason = directReason,
            glStarted = glStarted,
            computeAvailable = session.computeAvailable,
            computeReason = session.computeReason,
            thermalCap = session.thermalCap,
        )
        val delay = if (appliedDelayUs < 0L) 0L else appliedDelayUs
        val source = contentFps
        val shownOutput = if (direct) 0f else outputFps
        val frameCounters = session.frameCounters()
        val snap = InterpStats(
            mode = requested,
            effectiveMode = effective,
            contentFps = source,
            outputFps = shownOutput,
            // Direct (non-GL) path shows the decoder's frames as-is.
            displayedFps = if (direct) source else displayedFps,
            latencyMs = (delay / 1_000L).toInt().coerceAtLeast(0),
            gpu = glStarted && !direct,
            fallbackReason = reason,
            inputFrameCount = frameCounters.input,
            intermediateFrameCount = frameCounters.intermediate,
            missedFrameCount = frameCounters.missed,
            renderMode = if (direct || effective == InterpolationMode.OFF) InterpolationMode.OFF else renderMode,
        )
        if (statsFlow.value != snap) statsFlow.value = snap
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private inner class EngineBridge(
        private val token: Int,
    ) : GlInterpEngine.Bridge {
        override fun onDecoderSurfaceReady(surface: Surface) {
            mainHandler.post {
                if (token != engineToken || released) return@post
                decoderSurface = surface
                glStarted = true
                if (!direct) {
                    val bound = player
                    if (bound != null) runCatching { bound.setVideoSurface(surface) }
                }
                // A mode switch that arrived before GL was ready could not exit passthrough yet.
                syncPassthrough()
                publish()
            }
        }

        override fun onPipelineFailed(reason: String) {
            mainHandler.post {
                if (token != engineToken || released) return@post
                glStarted = false
                enterDirect(reason)
            }
        }

        override fun onPresentation(
            contentFps: Float,
            outputFps: Float,
            displayedFps: Float,
            delayUs: Long,
            renderMode: InterpolationMode,
        ) {
            if (token != engineToken || released || direct) return
            this@DefaultInterpolationHost.renderMode = renderMode
            if (this@DefaultInterpolationHost.contentFps <= 1f && contentFps > 1f) {
                this@DefaultInterpolationHost.contentFps = contentFps
            }
            this@DefaultInterpolationHost.outputFps = outputFps
            this@DefaultInterpolationHost.displayedFps = displayedFps
            setDelayUs(delayUs)
            publish()
        }
    }

    private companion object {
        const val TAG = "GrokInterp"
        const val HDR_REASON = "HDR"
    }
}


/** One daemon wait lane; release work remains on each original GL thread. */
private val glReaper = Executors.newSingleThreadExecutor { task ->
    Thread(task, "GrokGL-Reaper").apply { isDaemon = true }
}
