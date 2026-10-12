package com.grokplayer.ui.library

import com.grokplayer.domain.VideoItem

internal enum class LibrarySort {
    Date,
    Name,
    Duration,
    Size,
}

internal fun List<VideoItem>.matchingQuery(query: String): List<VideoItem> {
    if (query.isEmpty()) return this
    return filter { it.displayName.contains(query, ignoreCase = true) }
}

internal fun List<VideoItem>.arranged(field: LibrarySort, ascending: Boolean): List<VideoItem> {
    return sortedWith { left, right ->
        val primary = when (field) {
            LibrarySort.Date -> left.dateAddedEpochSec.compareTo(right.dateAddedEpochSec)
            LibrarySort.Name -> left.displayName.compareTo(right.displayName, ignoreCase = true)
            LibrarySort.Duration -> left.durationMs.compareTo(right.durationMs)
            LibrarySort.Size -> left.sizeBytes.compareTo(right.sizeBytes)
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

/** Name default is A–Z. Date, duration, and size start with the largest / newest. */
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
        LibrarySort.Date -> compareBy<FolderSortInfo> { it.newestAdded }
        LibrarySort.Duration -> compareBy<FolderSortInfo> { it.durationMs }
        LibrarySort.Size -> compareBy<FolderSortInfo> { it.sizeBytes }
    }
    return (if (ascending) primary else primary.reversed())
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        .thenBy { it.id }
}
