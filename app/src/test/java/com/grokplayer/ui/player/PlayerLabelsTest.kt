package com.grokplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerLabelsTest {
    @Test
    fun snapSpeed_roundsToFiveHundredthsWithinRange() {
        assertEquals(1.25f, snapSpeed(1.26f), 0.0001f)
        assertEquals(1.05f, snapSpeed(1.0 + 0.049f.toDouble()).let { it }, 0.0001f)
        assertEquals(0.5f, snapSpeed(0.1f), 0.0001f)
        assertEquals(4f, snapSpeed(9f), 0.0001f)
    }

    @Test
    fun codecLabel_mapsCommonMimeTypes() {
        assertEquals("AAC", codecLabel("audio/mp4a-latm"))
        assertEquals("E-AC-3", codecLabel("audio/eac3"))
        assertEquals("SRT", codecLabel("application/x-subrip"))
        assertEquals("XYZ", codecLabel("audio/xyz"))
        assertNull(codecLabel(null))
        assertNull(codecLabel("application/x-media3-cues"))
    }

    private fun snapSpeed(value: Double): Float = snapSpeed(value.toFloat())
}
