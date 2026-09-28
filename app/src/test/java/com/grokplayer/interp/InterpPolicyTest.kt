package com.grokplayer.interp

import com.grokplayer.domain.InterpolationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InterpPolicyTest {
    @Test
    fun thermalCap_stepsDownWithHeat() {
        assertEquals(InterpolationMode.MOTION, thermalCapFor(0)) // NONE
        assertEquals(InterpolationMode.MOTION, thermalCapFor(1)) // LIGHT
        assertEquals(InterpolationMode.BLEND, thermalCapFor(2)) // MODERATE
        assertEquals(InterpolationMode.OFF, thermalCapFor(3)) // SEVERE
        assertEquals(InterpolationMode.OFF, thermalCapFor(6)) // SHUTDOWN
    }

    @Test
    fun effectiveMode_honorsThermalCap() {
        fun resolve(requested: InterpolationMode, cap: InterpolationMode) = resolveEffectiveMode(
            requested = requested,
            speed = 1f,
            direct = false,
            glStarted = true,
            computeAvailable = true,
            thermalCap = cap,
        )
        assertEquals(InterpolationMode.MOTION, resolve(InterpolationMode.MOTION, InterpolationMode.MOTION))
        assertEquals(InterpolationMode.BLEND, resolve(InterpolationMode.MOTION, InterpolationMode.BLEND))
        assertEquals(InterpolationMode.OFF, resolve(InterpolationMode.MOTION, InterpolationMode.OFF))
        // A cap never raises the user's choice.
        assertEquals(InterpolationMode.BLEND, resolve(InterpolationMode.BLEND, InterpolationMode.MOTION))
    }

    @Test
    fun effectiveMode_defaultCapKeepsOldBehavior() {
        val mode = resolveEffectiveMode(
            requested = InterpolationMode.MOTION,
            speed = 1f,
            direct = false,
            glStarted = true,
            computeAvailable = false,
        )
        assertEquals(InterpolationMode.BLEND, mode)
    }

    @Test
    fun fallbackReason_reportsThermal() {
        val reason = resolveFallbackReason(
            requested = InterpolationMode.MOTION,
            direct = false,
            directReason = null,
            glStarted = true,
            computeAvailable = true,
            computeReason = null,
            thermalCap = InterpolationMode.BLEND,
        )
        assertEquals("thermal", reason)
        assertNull(
            resolveFallbackReason(
                requested = InterpolationMode.BLEND,
                direct = false,
                directReason = null,
                glStarted = true,
                computeAvailable = true,
                computeReason = null,
                thermalCap = InterpolationMode.BLEND,
            ),
        )
    }

    @Test
    fun blendProgress_convertsWallTimeToMediaTime() {
        // 24 fps source (41.7 ms gap), 20.85 ms of wall time.
        assertEquals(0.5f, blendProgress(20_850L, 41_700L, 1f), 0.001f)
        assertEquals(0.55f, blendProgress(20_850L, 41_700L, 1.1f), 0.001f)
        assertEquals(0.45f, blendProgress(20_850L, 41_700L, 0.9f), 0.001f)
        // Invalid speeds fall back to real time rather than freezing or exploding.
        assertEquals(0.5f, blendProgress(20_850L, 41_700L, 0f), 0.001f)
        assertEquals(0.5f, blendProgress(20_850L, 41_700L, Float.NaN), 0.001f)
    }

    @Test
    fun frameGeometry_swapsTextureSizeForSidewaysRotation() {
        val upright = FrameGeometry.of(1920, 1080, 0)
        assertEquals(FrameGeometry(1920, 1080, 1920, 1080, 0), upright)
        val sideways = FrameGeometry.of(1920, 1080, 90)
        assertEquals(FrameGeometry(1920, 1080, 1080, 1920, 90), sideways)
        assertEquals(FrameGeometry(1920, 1080, 1080, 1920, 270), FrameGeometry.of(1920, 1080, 270))
        assertEquals(FrameGeometry(1920, 1080, 1920, 1080, 180), FrameGeometry.of(1920, 1080, 180))
    }
}
