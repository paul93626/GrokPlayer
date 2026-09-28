package com.grokplayer.interp

import android.view.Surface
import com.grokplayer.domain.AspectMode
import com.grokplayer.domain.InterpolationMode
import java.util.LinkedHashMap

internal data class FrameGeometry(
    val bufferW: Int,
    val bufferH: Int,
    val texW: Int,
    val texH: Int,
    val rotation: Int,
) {
    companion object {
        val EMPTY = FrameGeometry(0, 0, 0, 0, 0)

        /** [rotation] is already normalized to 0/90/180/270. */
        fun of(codedW: Int, codedH: Int, rotation: Int): FrameGeometry {
            val sideways = rotation == 90 || rotation == 270
            return FrameGeometry(
                bufferW = codedW,
                bufferH = codedH,
                texW = if (sideways) codedH else codedW,
                texH = if (sideways) codedW else codedH,
                rotation = rotation,
            )
        }
    }
}

/** Cross-thread inputs. GL reads volatiles; timestamp mappings and counters are locked. */
internal class InterpSession {
    @Volatile var positionUs: Long = 0L
    @Volatile var mode: InterpolationMode = InterpolationMode.OFF
    @Volatile var speed: Float = 1f
    @Volatile var targetFps: Int = 0
    @Volatile var aspect: AspectMode = AspectMode.FIT
    @Volatile var viewW: Int = 0
    @Volatile var viewH: Int = 0
    @Volatile var layoutW: Int = 0
    @Volatile var layoutH: Int = 0
    /**
     * Decoder buffer size, upright texture size and rotation, published as one
     * immutable snapshot so the GL thread never reads a half-applied rotation.
     */
    @Volatile var geometry: FrameGeometry = FrameGeometry.EMPTY

    /** Highest mode the device's thermal state currently allows. */
    @Volatile var thermalCap: InterpolationMode = InterpolationMode.MOTION
    @Volatile var refreshHz: Float = 60f
    @Volatile var displaySurface: Surface? = null
    @Volatile var direct: Boolean = false
    @Volatile var computeAvailable: Boolean = false
    @Volatile var computeReason: String? = null

    private val framePtsBySurfaceTimestamp = LinkedHashMap<Long, Long>()
    private val statsLock = Any()
    private var inputFrameCount = 0L
    private var intermediateFrameCount = 0L
    private var missedFrameCount = 0L

    fun clearPendingFrames() {
        synchronized(statsLock) { framePtsBySurfaceTimestamp.clear() }
    }

    fun addFrameMetadata(releaseTimeNs: Long, presentationTimeUs: Long) {
        synchronized(statsLock) {
            inputFrameCount++
            val key = if (releaseTimeNs > 0L) releaseTimeNs else presentationTimeUs * 1_000L
            framePtsBySurfaceTimestamp[key] = presentationTimeUs
            while (framePtsBySurfaceTimestamp.size > MAX_PENDING_FRAME_PTS) {
                val oldest = framePtsBySurfaceTimestamp.entries.iterator()
                if (!oldest.hasNext()) break
                oldest.next()
                oldest.remove()
            }
        }
    }

    fun takeFramePts(surfaceTimestampNs: Long): Long? {
        synchronized(statsLock) {
            return framePtsBySurfaceTimestamp.remove(surfaceTimestampNs)
        }
    }

    fun recordMissedFrame() {
        synchronized(statsLock) { missedFrameCount++ }
    }

    fun recordIntermediateFrame() {
        synchronized(statsLock) { intermediateFrameCount++ }
    }

    fun clearInterpolationCounts() {
        synchronized(statsLock) {
            intermediateFrameCount = 0L
            missedFrameCount = 0L
        }
    }

    fun clearFrameCounters() {
        synchronized(statsLock) {
            inputFrameCount = 0L
            intermediateFrameCount = 0L
            missedFrameCount = 0L
        }
    }

    fun resetPlaybackSegment() {
        synchronized(statsLock) {
            framePtsBySurfaceTimestamp.clear()
            inputFrameCount = 0L
            intermediateFrameCount = 0L
            missedFrameCount = 0L
        }
    }

    fun frameCounters(): FrameCounters = synchronized(statsLock) {
        FrameCounters(inputFrameCount, intermediateFrameCount, missedFrameCount)
    }

    data class FrameCounters(
        val input: Long,
        val intermediate: Long,
        val missed: Long,
    )

    private companion object {
        const val MAX_PENDING_FRAME_PTS = 32
    }
}
