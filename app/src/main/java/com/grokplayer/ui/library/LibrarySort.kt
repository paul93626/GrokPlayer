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
