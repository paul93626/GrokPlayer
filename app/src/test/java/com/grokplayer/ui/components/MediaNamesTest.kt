package com.grokplayer.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaNamesTest {
    @Test
    fun displayTitle_stripsOnlyTheMediaExtension() {
        assertEquals("Long_Lecture_720p60", displayTitle("Long_Lecture_720p60.mp4"))
        assertEquals("clip.v2", displayTitle("clip.v2.mkv"))
        assertEquals("no extension", displayTitle("no extension"))
        assertEquals(".mp4", displayTitle(".mp4"))
    }

    @Test
    fun softBreaks_addsBreakAfterSeparatorsOnly() {
        assertEquals("a_\u200Bb-\u200Bc", softBreaks("a_b-c"))
        assertEquals("plain", softBreaks("plain"))
    }

    @Test
    fun resolutionLabel_usesTheShortSide() {
        assertEquals("1080p", resolutionLabel(1920, 1080))
        assertEquals("1080p", resolutionLabel(1080, 1920))
        assertEquals("4K", resolutionLabel(3840, 2160))
        assertEquals("360p", resolutionLabel(640, 360))
        assertNull(resolutionLabel(0, 0))
    }
}
