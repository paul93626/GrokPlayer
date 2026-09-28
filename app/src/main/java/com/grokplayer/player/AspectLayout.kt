package com.grokplayer.player

import com.grokplayer.domain.AspectMode
import kotlin.math.roundToInt

/**
 * Where a video frame sits inside the player view.
 * [viewportX]/[viewportY] are top-left pixels in Android coordinates.
 * Crop rect is normalized texture space (0..1), origin top-left of the upright frame.
 * OpenGL callers flip Y when applying the viewport.
 */
data class FramePlacement(
    val viewportX: Int,
    val viewportY: Int,
    val viewportW: Int,
    val viewportH: Int,
    val cropU0: Float,
    val cropV0: Float,
    val cropU1: Float,
    val cropV1: Float,
)

object AspectLayout {
    fun place(
        viewW: Int,
        viewH: Int,
        videoW: Int,
        videoH: Int,
        mode: AspectMode,
    ): FramePlacement {
        if (viewW <= 0 || viewH <= 0) {
            return FramePlacement(0, 0, 1, 1, 0f, 0f, 1f, 1f)
        }
        val srcW = if (videoW <= 0) viewW else videoW
        val srcH = if (videoH <= 0) viewH else videoH
        return when (mode) {
            AspectMode.STRETCH -> full(viewW, viewH)
            AspectMode.CROP -> crop(viewW, viewH, srcW, srcH)
            AspectMode.FIT -> fitRatio(viewW, viewH, srcW.toFloat() / srcH.toFloat())
            AspectMode.RATIO_16_9 -> fitRatio(viewW, viewH, 16f / 9f)
            AspectMode.RATIO_4_3 -> fitRatio(viewW, viewH, 4f / 3f)
        }
    }

    private fun full(viewW: Int, viewH: Int) = FramePlacement(
        viewportX = 0,
        viewportY = 0,
        viewportW = viewW,
        viewportH = viewH,
        cropU0 = 0f,
        cropV0 = 0f,
        cropU1 = 1f,
        cropV1 = 1f,
    )

    private fun fitRatio(viewW: Int, viewH: Int, ratio: Float): FramePlacement {
        val safeRatio = if (ratio.isFinite() && ratio > 0.05f) ratio else 16f / 9f
        val viewRatio = viewW.toFloat() / viewH.toFloat()
        val vpW: Int
        val vpH: Int
        if (safeRatio > viewRatio) {
            vpW = viewW
            vpH = (viewW / safeRatio).roundToInt().coerceIn(1, viewH)
        } else {
            vpH = viewH
            vpW = (viewH * safeRatio).roundToInt().coerceIn(1, viewW)
        }
        return FramePlacement(
            viewportX = (viewW - vpW) / 2,
            viewportY = (viewH - vpH) / 2,
            viewportW = vpW,
            viewportH = vpH,
            cropU0 = 0f,
            cropV0 = 0f,
            cropU1 = 1f,
            cropV1 = 1f,
        )
    }

    private fun crop(viewW: Int, viewH: Int, videoW: Int, videoH: Int): FramePlacement {
        val scale = maxOf(viewW.toFloat() / videoW.toFloat(), viewH.toFloat() / videoH.toFloat())
        val shownW = videoW * scale
        val shownH = videoH * scale
        val fracX = (viewW / shownW).coerceIn(0.05f, 1f)
        val fracY = (viewH / shownH).coerceIn(0.05f, 1f)
        val u0 = (1f - fracX) / 2f
        val v0 = (1f - fracY) / 2f
        return FramePlacement(
            viewportX = 0,
            viewportY = 0,
            viewportW = viewW,
            viewportH = viewH,
            cropU0 = u0,
            cropV0 = v0,
            cropU1 = u0 + fracX,
            cropV1 = v0 + fracY,
        )
    }
}
