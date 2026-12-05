@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.grokplayer.player

import androidx.media3.common.text.CueGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleDelayTest {
    private fun group(ms: Long) = CueGroup(emptyList(), ms * 1000L)

    @Test
    fun nothingDueBeforeDelayedTime() {
        val pending = ArrayDeque(listOf(group(1_000L)))
        assertNull(dueCues(pending, positionMs = 2_999L, delayMs = 2_000L))
        assertEquals(1, pending.size)
    }

    @Test
    fun latestDueGroupWinsAndEarlierAreDropped() {
        val second = group(2_000L)
        val third = group(5_000L)
        val pending = ArrayDeque(listOf(group(1_000L), second, third))
        // Due at 4 s with a 1 s delay: groups at 1 s and 2 s are due (3 s <= 4 s), 5 s is not (6 s > 4 s).
        assertEquals(second, dueCues(pending, positionMs = 4_000L, delayMs = 1_000L))
        assertEquals(1, pending.size)
        assertEquals(third, pending.first())
    }
}
