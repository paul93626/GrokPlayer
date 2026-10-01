package com.grokplayer.data

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

class BookmarkSafetyTest {
    @Test fun preservesFirstCorruptPayloadExactly() {
        val truncated = "{\"content://fixture\":{"
        assertEquals(truncated, preserveCorruptBookmark(null, truncated))
        assertEquals(truncated, preserveCorruptBookmark(truncated, truncated))
    }
    @Test(expected = BookmarkRecoveryNotice::class) fun refusesToOverwriteDifferentRecoveryEvidence() {
        preserveCorruptBookmark("first original", "second original")
    }
    @Test fun acceptsWholeNonnegativeTimes() {
        assertEquals(0L, bookmarkNumber(0)); assertEquals(20_000L, bookmarkNumber(20_000L))
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsNegativeTimes() { bookmarkNumber(-1) }
    @Test(expected = IllegalArgumentException::class) fun rejectsStringFields() { bookmarkNumber("1000") }
    @Test(expected = IllegalArgumentException::class) fun rejectsFractionalTimes() { bookmarkNumber(1.5) }
    @Test fun ordinarySavePublishesRecoveryWarning() = runBlocking {
        var warned = false
        persistBookmarkWithRecovery(save = { throw BookmarkRecoveryNotice() }, onRecovery = { warned = true })
        assertTrue(warned)
    }
    @Test fun successfulSaveDoesNotWarn() = runBlocking {
        var warned = false
        persistBookmarkWithRecovery(save = {}, onRecovery = { warned = true })
        assertFalse(warned)
    }
    @Test(expected = java.util.concurrent.CancellationException::class)
    fun cancellationPropagates() = runBlocking {
        persistBookmarkWithRecovery(save = { throw java.util.concurrent.CancellationException() }, onRecovery = {})
    }
}
