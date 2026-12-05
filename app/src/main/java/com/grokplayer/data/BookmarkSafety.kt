package com.grokplayer.data

internal class BookmarkRecoveryNotice : IllegalStateException("Bookmark recovery is required")

/** Preserve the first quarantined original; a different corruption must never overwrite it. */
internal fun preserveCorruptBookmark(previous: String?, raw: String): String {
    if (previous != null && previous != raw) throw BookmarkRecoveryNotice()
    return raw
}

internal fun bookmarkNumber(value: Any?): Long {
    require(value is Number) { "Bookmark field must be a number" }
    val parsed = value.toString().toLongOrNull()
    require(parsed != null && parsed >= 0L) { "Invalid bookmark field" }
    return parsed
}

/** Shared by periodic, pause and release writes; a recovery notice is never silently swallowed. */
internal suspend fun persistBookmarkWithRecovery(save: suspend () -> Unit, onRecovery: () -> Unit) {
    try {
        save()
    } catch (cancelled: kotlin.coroutines.cancellation.CancellationException) {
        throw cancelled
    } catch (_: BookmarkRecoveryNotice) {
        onRecovery()
    } catch (_: Exception) {
        // An unavailable provider must not interrupt playback; existing records remain intact.
    }
}
