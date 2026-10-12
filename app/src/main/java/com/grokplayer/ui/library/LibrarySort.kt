package com.grokplayer.ui.library

import com.grokplayer.domain.Bookmark
import com.grokplayer.domain.VideoItem

internal enum class LibrarySort {
    Date,
    Name,
    Duration,
    Size,
    Recent,
}

internal fun List<VideoItem>.matchingQuery(query: String): List<VideoItem> {
    if (query.isEmpty()) return this
    return filter { it.displayName.contains(query, ignoreCase = true) }
}

/** Videos with a saved position that still has something to resume, most recently played first. */
internal fun List<VideoItem>.continueWatching(bookmarks: Map<String, Bookmark>, limit: Int = 10): List<VideoItem> {
    return filter { resumeFraction(it, bookmarks[it.uri.toString()])?.let { fraction -> fraction in 0.01f..0.95f } == true }
        .sortedByDescending { bookmarks[it.uri.toString()]?.updatedAtEpochMs ?: 0L }
        .take(limit)
}

internal fun List<VideoItem>.arranged(
    field: LibrarySort,
    ascending: Boolean,
    bookmarks: Map<String, Bookmark> = emptyMap(),
): List<VideoItem> {
    val playedAt = { item: VideoItem -> bookmarks[item.uri.toString()]?.updatedAtEpochMs ?: 0L }
    return sortedWith { left, right ->
        val primary = when (field) {
            LibrarySort.Date -> left.dateAddedEpochSec.compareTo(right.dateAddedEpochSec)
            LibrarySort.Name -> left.displayName.compareTo(right.displayName, ignoreCase = true)
            LibrarySort.Duration -> left.durationMs.compareTo(right.durationMs)
            LibrarySort.Size -> left.sizeBytes.compareTo(right.sizeBytes)
            LibrarySort.Recent -> playedAt(left).compareTo(playedAt(right))
        }
        val directed = if (ascending) primary else -primary
        if (directed != 0) {
            directed
        } else {
            val byName = left.displayName.compareTo(right.displayName, ignoreCase = true)
            if (byName != 0) byName else left.id.compareTo(right.id)
        }
    }
}

/** Name default is A–Z. Date, duration, size, and recent start with the largest / newest. */
internal fun initialAscending(field: LibrarySort): Boolean = field == LibrarySort.Name

/** Folder dates use the newest video; duration and size include all contained videos. */
internal data class FolderSortInfo(
    val id: String,
    val name: String,
    val newestAdded: Long = 0,
    val durationMs: Long = 0,
    val sizeBytes: Long = 0,
) {
    fun including(date: Long, duration: Long, size: Long) = copy(
        newestAdded = maxOf(newestAdded, date),
        durationMs = durationMs + duration.coerceAtLeast(0),
        sizeBytes = sizeBytes + size.coerceAtLeast(0),
    )
}

internal fun folderComparator(field: LibrarySort, ascending: Boolean): Comparator<FolderSortInfo> {
    val primary = when (field) {
        LibrarySort.Name -> compareBy(String.CASE_INSENSITIVE_ORDER) { folder: FolderSortInfo -> folder.name }
        // Folders have no single play time; Recent falls back to newest added.
        LibrarySort.Date, LibrarySort.Recent -> compareBy<FolderSortInfo> { it.newestAdded }
        LibrarySort.Duration -> compareBy<FolderSortInfo> { it.durationMs }
        LibrarySort.Size -> compareBy<FolderSortInfo> { it.sizeBytes }
    }
    return (if (ascending) primary else primary.reversed())
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        .thenBy { it.id }
}
