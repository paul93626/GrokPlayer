package com.grokplayer.interp

import com.grokplayer.domain.InterpolationMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun resolveEffectiveMode(
    requested: InterpolationMode,
    speed: Float,
    direct: Boolean,
    glStarted: Boolean,
    computeAvailable: Boolean,
    thermalCap: InterpolationMode = InterpolationMode.MOTION,
): InterpolationMode {
    if (direct) return InterpolationMode.OFF
    if (requested == InterpolationMode.OFF || speed !in 0.9f..1.1f) return InterpolationMode.OFF
    val capped = capMode(requested, thermalCap)
    if (capped == InterpolationMode.MOTION && glStarted && !computeAvailable) {
        return InterpolationMode.BLEND
    }
    return capped
}

/** Direct-path reason when interpolation is simply off; not a fallback, so never shown. */
internal const val PASSTHROUGH_REASON = "passthrough"

internal fun resolveFallbackReason(
    requested: InterpolationMode,
    direct: Boolean,
    directReason: String?,
    glStarted: Boolean,
    computeAvailable: Boolean,
    computeReason: String?,
    thermalCap: InterpolationMode = InterpolationMode.MOTION,
): String? {
    if (direct) return directReason.takeUnless { it == PASSTHROUGH_REASON }
    if (requested.ordinal > thermalCap.ordinal) return "thermal"
    if (requested == InterpolationMode.MOTION && glStarted && !computeAvailable) {
        return computeReason ?: "no compute"
    }
    return null
}

/** The lower of two modes, in OFF < BLEND < MOTION order. */
internal fun capMode(requested: InterpolationMode, cap: InterpolationMode): InterpolationMode =
    if (requested.ordinal > cap.ordinal) cap else requested

/**
 * Maps [android.os.PowerManager] thermal status to the costliest mode allowed.
 * MODERATE (2) drops motion estimation; SEVERE (3) and worse turn interpolation off.
 */
internal fun thermalCapFor(status: Int): InterpolationMode = when {
    status >= THERMAL_STATUS_SEVERE -> InterpolationMode.OFF
    status >= THERMAL_STATUS_MODERATE -> InterpolationMode.BLEND
    else -> InterpolationMode.MOTION
}

private const val THERMAL_STATUS_MODERATE = 2
private const val THERMAL_STATUS_SEVERE = 3

/**
 * How far the displayed frame should move from the previous source frame
 * toward the newest one. The newest frame just arrived, so elapsed 0 shows
 * the previous frame and one source-frame of media time shows the newest.
 * [speed] converts wall-clock elapsed time into media time.
 */
internal fun blendProgress(elapsedUs: Long, gapUs: Long, speed: Float = 1f): Float {
    if (gapUs <= 0L) return 0f
    val elapsed = if (elapsedUs > 0L) elapsedUs else 0L
    val rate = if (speed.isFinite() && speed > 0f) speed else 1f
    return (elapsed.toFloat() * rate / gapUs.toFloat()).coerceIn(0f, 1f)
}

/** q = round(t / (1/steps)) * (1/steps), steps = round(targetHz / contentFps) in 1..8. */
internal fun quantizeMixT(t: Float, contentFps: Float, targetHz: Float): Float {
    val tc = if (t.isFinite()) t.coerceIn(0f, 1f) else 0f
    if (!(contentFps >= 1f) || !(targetHz >= 1f)) return tc
    val steps = (targetHz / contentFps).roundToInt().coerceIn(1, 8)
    val inv = 1f / steps.toFloat()
    val k = (tc / inv).roundToInt().coerceIn(0, steps)
    return (k * inv).coerceIn(0f, 1f)
}

internal fun clipReason(text: String): String {
    val oneLine = text.replace('\n', ' ').replace('\r', ' ').trim()
    if (oneLine.isEmpty()) return "egl"
    return if (oneLine.length <= 120) oneLine else oneLine.take(120)
}

internal fun normalizeRotation(degrees: Int): Int {
    val wrapped = ((degrees % 360) + 360) % 360
    return when (wrapped) {
        90, 180, 270 -> wrapped
        else -> 0
    }
}

internal data class MotionGrid(
    val meW: Int,
    val meH: Int,
    val scale: Float,
    val cropU1: Float,
    val cropV1: Float,
)

/** Downscale grid at or below 480px on the long side, cropped to a multiple of 8. */
internal fun motionGrid(texW: Int, texH: Int): MotionGrid? {
    if (texW < 8 || texH < 8) return null
    val longSide = max(texW, texH).toFloat()
    val scale = min(1f, 480f / longSide)
    if (!(scale > 0f)) return null
    val meW = ((texW * scale).toInt() / 8) * 8
    val meH = ((texH * scale).toInt() / 8) * 8
    if (meW < 8 || meH < 8) return null
    val cropU1 = (meW / (texW * scale)).coerceIn(0f, 1f)
    val cropV1 = (meH / (texH * scale)).coerceIn(0f, 1f)
    return MotionGrid(meW, meH, scale, cropU1, cropV1)
}
