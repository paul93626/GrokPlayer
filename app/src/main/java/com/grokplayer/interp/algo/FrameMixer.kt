package com.grokplayer.interp.algo

import kotlin.math.abs
import kotlin.math.roundToInt

object FrameMixer {
    fun mixLuma(
        luma0: ByteArray,
        luma1: ByteArray,
        width: Int,
        height: Int,
        field: MotionField,
        t: Float,
        occlusionThreshold: Int = 48,
    ): ByteArray {
        if (width <= 0 || height <= 0) return ByteArray(0)
        val tc = if (t.isFinite()) t.coerceIn(0f, 1f) else 0f
        val out = ByteArray(width * height)
        val haveField = field.blocksX > 0 &&
            field.blocksY > 0 &&
            field.blockSize > 0 &&
            field.mvX.isNotEmpty() &&
            field.mvY.isNotEmpty()
        val xMax = (width - 1).toFloat()
        val yMax = (height - 1).toFloat()
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val mvx: Int
                val mvy: Int
                if (!haveField) {
                    mvx = 0
                    mvy = 0
                } else {
                    val bx = (x / field.blockSize).coerceIn(0, field.blocksX - 1)
                    val by = (y / field.blockSize).coerceIn(0, field.blocksY - 1)
                    val index = by * field.blocksX + bx
                    mvx = if (index in field.mvX.indices) field.mvX[index] else 0
                    mvy = if (index in field.mvY.indices) field.mvY[index] else 0
                }
                val s0 = sample(luma0, width, height, xMax, yMax, x - tc * mvx, y - tc * mvy)
                val s1 = sample(luma1, width, height, xMax, yMax, x + (1f - tc) * mvx, y + (1f - tc) * mvy)
                val mixed = if (abs(s0 - s1) > occlusionThreshold) {
                    if (tc < 0.5f) s0 else s1
                } else {
                    (1f - tc) * s0 + tc * s1
                }
                out[row + x] = mixed.roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    private fun sample(
        luma: ByteArray,
        width: Int,
        height: Int,
        xMax: Float,
        yMax: Float,
        x: Float,
        y: Float,
    ): Float {
        val xc = if (x.isFinite()) x.coerceIn(0f, xMax) else 0f
        val yc = if (y.isFinite()) y.coerceIn(0f, yMax) else 0f
        val x0 = xc.toInt()
        val y0 = yc.toInt()
        val x1 = if (x0 + 1 < width) x0 + 1 else x0
        val y1 = if (y0 + 1 < height) y0 + 1 else y0
        val fx = xc - x0
        val fy = yc - y0
        val i00 = luma[y0 * width + x0].toInt() and 0xFF
        val i10 = luma[y0 * width + x1].toInt() and 0xFF
        val i01 = luma[y1 * width + x0].toInt() and 0xFF
        val i11 = luma[y1 * width + x1].toInt() and 0xFF
        val top = i00 + (i10 - i00) * fx
        val bot = i01 + (i11 - i01) * fx
        return top + (bot - top) * fy
    }
}
