package com.grokplayer.interp.algo

import com.grokplayer.domain.InterpolationMode
import com.grokplayer.interp.blendProgress
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InterpolationAlgoTest {
    @Test
    fun shiftByOnePixel_locksInteriorBlocks() {
        val width = 24
        val height = 8
        val frame0 = ByteArray(width * height) { index -> (index % width).toByte() }
        val frame1 = ByteArray(width * height) { index ->
            val x = index % width
            (x - 1).coerceAtLeast(0).toByte()
        }
        val field = CpuMotionEstimator().estimate(frame0, frame1, width, height)
        assertEquals(3, field.blocksX)
        assertEquals(1, field.blocksY)
        assertEquals(8, field.blockSize)
        assertArrayEquals(intArrayOf(1, 1, 0), field.mvX)
        assertArrayEquals(intArrayOf(0, 0, 0), field.mvY)
    }

    @Test
    fun tinyFrame_returnsEmptyField() {
        val field = CpuMotionEstimator().estimate(ByteArray(16), ByteArray(16), 4, 4)
        assertEquals(0, field.blocksX)
        assertEquals(0, field.mvX.size)
    }

    @Test
    fun equalSad_prefersZeroMotion() {
        val width = 8
        val height = 8
        val flat = ByteArray(width * height) { 40.toByte() }
        val field = CpuMotionEstimator().estimate(flat, flat, width, height)
        assertEquals(0, field.mvX[0])
        assertEquals(0, field.mvY[0])
    }

    @Test
    fun mixerAtZero_returnsFirstFrame() {
        val width = 8
        val height = 8
        val a = ByteArray(width * height) { 10.toByte() }
        val b = ByteArray(width * height) { 200.toByte() }
        val mixed = FrameMixer.mixLuma(a, b, width, height, zeroField(), 0f)
        assertEquals(10, mixed[0].toInt() and 0xFF)
    }

    @Test
    fun mixerOcclusion_picksNearerSource() {
        val width = 8
        val height = 8
        val a = ByteArray(width * height) { 10.toByte() }
        val b = ByteArray(width * height) { 200.toByte() }
        val early = FrameMixer.mixLuma(a, b, width, height, zeroField(), 0.2f)
        val late = FrameMixer.mixLuma(a, b, width, height, zeroField(), 0.8f)
        assertEquals(10, early[3].toInt() and 0xFF)
        assertEquals(200, late[3].toInt() and 0xFF)
    }

    @Test
    fun mixerSimilarPixels_blends() {
        val width = 8
        val height = 8
        val a = ByteArray(width * height) { 10.toByte() }
        val b = ByteArray(width * height) { 30.toByte() }
        val mixed = FrameMixer.mixLuma(a, b, width, height, zeroField(), 0.5f)
        assertEquals(20, mixed[0].toInt() and 0xFF)
    }

    @Test
    fun clockBracket_midpoint() {
        val clock = FrameClock()
        clock.push(0L)
        clock.push(40_000L)
        val bracket = clock.bracket(20_000L)
        assertEquals(0L, bracket?.olderPtsUs)
        assertEquals(40_000L, bracket?.newerPtsUs)
        assertEquals(0.5f, bracket?.t)
    }

    @Test
    fun clockRejectsTinyOrHugeGap() {
        val tiny = FrameClock()
        tiny.push(0L)
        tiny.push(500L)
        assertNull(tiny.bracket(200L))

        val huge = FrameClock()
        huge.push(0L)
        huge.push(600_000L)
        assertNull(huge.bracket(100_000L))
    }

    @Test
    fun clockSeekBackward_resets() {
        val clock = FrameClock()
        clock.push(50_000L)
        clock.push(90_000L)
        clock.push(10_000L)
        assertNull(clock.bracket(70_000L))
        clock.push(50_000L)
        assertEquals(0.5f, clock.bracket(30_000L)?.t)
    }

    @Test
    fun blendProgress_rampsAcrossTheHeldFrame() {
        assertEquals(0f, blendProgress(0L, 41_000L), 0.001f)
        assertEquals(0.5f, blendProgress(20_500L, 41_000L), 0.001f)
        assertEquals(1f, blendProgress(41_000L, 41_000L), 0.001f)
        assertEquals(1f, blendProgress(80_000L, 41_000L), 0.001f)
    }

    @Test
    fun latencyPolicy_boundsAndBypasses() {
        assertEquals(0L, LatencyPolicy.delayUsFor(InterpolationMode.OFF, 40_000L, 1f))
        assertEquals(0L, LatencyPolicy.delayUsFor(InterpolationMode.MOTION, 40_000L, 2f))
        assertEquals(0L, LatencyPolicy.delayUsFor(InterpolationMode.BLEND, 0L, 1f))
        assertEquals(40_000L, LatencyPolicy.delayUsFor(InterpolationMode.MOTION, 40_000L, 1f))
        assertEquals(15_000L, LatencyPolicy.delayUsFor(InterpolationMode.BLEND, 8_000L, 1f))
        assertEquals(100_000L, LatencyPolicy.delayUsFor(InterpolationMode.MOTION, 180_000L, 1.05f))
    }

    private fun zeroField() = MotionField(1, 1, 8, intArrayOf(0), intArrayOf(0))
}
