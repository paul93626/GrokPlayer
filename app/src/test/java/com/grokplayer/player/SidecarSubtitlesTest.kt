package com.grokplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SidecarSubtitlesTest {
    @Test
    fun picksSameNameSubtitle() {
        val video = "Band.Of.Brothers.Part.01.DTS-HD.MA.5.1.mkv"
        val siblings = listOf(video, "Band.Of.Brothers.Part.01.DTS-HD.MA.5.1.srt", "Band.Of.Brothers.Part.02.DTS-HD.MA.5.1.srt")
        assertEquals("Band.Of.Brothers.Part.01.DTS-HD.MA.5.1.srt", pickSidecar(video, siblings, "ko"))
    }

    @Test
    fun prefersDeviceLanguageThenPlain() {
        val siblings = listOf("Movie.en.srt", "Movie.srt", "Movie.ko.ass")
        assertEquals("Movie.ko.ass", pickSidecar("Movie.mkv", siblings, "ko"))
        assertEquals("Movie.srt", pickSidecar("Movie.mkv", siblings, "fr"))
    }

    @Test
    fun ignoresOtherFilesAndPrefixes() {
        assertNull(pickSidecar("Movie.mkv", listOf("Movie.mkv", "Movie.nfo", "Movie2.srt", "Movie.smi"), "ko"))
    }
}
