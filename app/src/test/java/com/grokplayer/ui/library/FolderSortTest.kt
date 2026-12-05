package com.grokplayer.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderSortTest {
    private val folders = listOf(
        FolderSortInfo("a", "Alpha", newestAdded = 20, durationMs = 300, sizeBytes = 100),
        FolderSortInfo("b", "beta", newestAdded = 30, durationMs = 100, sizeBytes = 300),
        FolderSortInfo("c", "Camera", newestAdded = 10, durationMs = 200, sizeBytes = 200),
    )

    @Test fun everyCriterionChangesFolderOrderInBothDirections() {
        val expected = mapOf(
            LibrarySort.Name to listOf("a", "b", "c"),
            LibrarySort.Date to listOf("c", "a", "b"),
            LibrarySort.Duration to listOf("b", "c", "a"),
            LibrarySort.Size to listOf("a", "c", "b"),
        )
        expected.forEach { (field, ids) ->
            assertEquals(ids, folders.sortedWith(folderComparator(field, true)).map { it.id })
            assertEquals(ids.reversed(), folders.sortedWith(folderComparator(field, false)).map { it.id })
        }
    }

    @Test fun tiesHaveStableNamesAndIdsEvenWhenDescending() {
        val tied = listOf(FolderSortInfo("2", "alpha"), FolderSortInfo("3", "Beta"), FolderSortInfo("1", "Alpha"))
        assertEquals(listOf("1", "2", "3"), tied.sortedWith(folderComparator(LibrarySort.Date, false)).map { it.id })
    }

    @Test fun totalsUseNewestDateAndDoNotSubtractUnknownMetadata() {
        val folder = FolderSortInfo("root", "Root")
            .including(date = 30, duration = 100, size = 200)
            .including(date = 10, duration = 300, size = 400)
            .including(date = 20, duration = -1, size = -1)
        assertEquals(30L, folder.newestAdded)
        assertEquals(400L, folder.durationMs)
        assertEquals(600L, folder.sizeBytes)
    }
}
