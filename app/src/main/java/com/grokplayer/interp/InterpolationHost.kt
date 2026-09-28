package com.grokplayer.interp

import android.content.Context
import android.view.Surface
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.grokplayer.domain.AspectMode
import com.grokplayer.domain.AudioLatencySink
import com.grokplayer.domain.InterpolationMode
import kotlinx.coroutines.flow.StateFlow

data class InterpStats(
    val mode: InterpolationMode = InterpolationMode.OFF,
    val effectiveMode: InterpolationMode = InterpolationMode.OFF,
    val contentFps: Float = 0f,
    val outputFps: Float = 0f,
    /** Distinct pictures per second actually shown (source + generated); outputFps counts every swap. */
    val displayedFps: Float = 0f,
    val latencyMs: Int = 0,
    val gpu: Boolean = false,
    val fallbackReason: String? = null,
    val inputFrameCount: Long = 0L,
    val intermediateFrameCount: Long = 0L,
    val missedFrameCount: Long = 0L,
    val renderMode: InterpolationMode = InterpolationMode.OFF,
)

/**
 * Video output. The player never calls [ExoPlayer.setVideoSurface] itself.
 * Implementation: [DefaultInterpolationHost]. Keep this interface stable.
 */
@UnstableApi
interface InterpolationHost {
    val stats: StateFlow<InterpStats>

    fun attach(player: ExoPlayer)
    fun detach()
    fun setDisplaySurface(surface: Surface?)
    fun setDisplaySize(width: Int, height: Int)
    fun setVideoSize(width: Int, height: Int)
    fun setAspectMode(mode: AspectMode)
    fun setMode(mode: InterpolationMode)
    fun setTargetFps(fps: Int)
    fun setPlaybackSpeed(speed: Float)
    fun release()
}

@UnstableApi
fun createInterpolationHost(context: Context, latencySink: AudioLatencySink): InterpolationHost =
    DefaultInterpolationHost(context.applicationContext, latencySink)
