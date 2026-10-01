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
