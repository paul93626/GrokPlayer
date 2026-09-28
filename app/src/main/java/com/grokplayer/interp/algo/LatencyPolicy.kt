package com.grokplayer.interp.algo

import com.grokplayer.domain.InterpolationMode

object LatencyPolicy {
    fun delayUsFor(mode: InterpolationMode, frameDurationUs: Long, speed: Float): Long {
        if (mode == InterpolationMode.OFF) return 0L
        if (speed !in 0.9f..1.1f) return 0L
        if (frameDurationUs <= 0L) return 0L
        return frameDurationUs.coerceIn(MIN_DELAY_US, MAX_DELAY_US)
    }

    private const val MIN_DELAY_US = 15_000L
    private const val MAX_DELAY_US = 100_000L
}
