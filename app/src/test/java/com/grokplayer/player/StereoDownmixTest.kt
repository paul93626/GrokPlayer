package com.grokplayer.player

import androidx.media3.common.audio.ChannelMixingMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoDownmixTest {

    @Test
    fun monoAndStereoAreIdentity() {
        assertTrue(stereoDownmixMatrix(1).isIdentity)
        assertTrue(stereoDownmixMatrix(2).isIdentity)
    }

    @Test
    fun fivePointOneMixesDialogueToBothSpeakersAndDropsLfe() {
        val m = stereoDownmixMatrix(6)
        assertEquals(2, m.outputChannelCount)
        assertFalse(m.isIdentity)

        // coefficients[input * outputChannelCount + output]
        fun toL(input: Int) = m.getMixingCoefficient(input, 0)
        fun toR(input: Int) = m.getMixingCoefficient(input, 1)

        assertEquals(0f, toL(3), 0f) // LFE
        assertEquals(0f, toR(3), 0f)
        assertEquals(toL(2), toR(2), 1e-6f) // center feeds L and R equally
        assertEquals(0f, m.getMixingCoefficient(0, 1), 0f) // L-in -> R-out

        val toLSum = (0 until 6).sumOf { toL(it).toDouble() }
        assertEquals(1.0, toLSum, 1e-4)
    }

    @Test
    fun everyMultichannelCountBuildsStereoMatrix() {
        for (count in 3..8) {
            val m = stereoDownmixMatrix(count)
            assertEquals(count, m.inputChannelCount)
            assertEquals(2, m.outputChannelCount)
        }
    }
}
