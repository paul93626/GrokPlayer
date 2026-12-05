package com.grokplayer.ui.library

import org.junit.Assert.*
import org.junit.Test

class LibraryFoldersTest {
    @Test fun opensOnlyImmediateChildrenAndPreservesFullIdentity() {
        assertEquals("Movies", directChildFolderPath("Movies/Travel/Jeju", ""))
        assertEquals("Movies/Travel", directChildFolderPath("Movies/Travel/Jeju", "Movies"))
        assertEquals("Movies/Travel/Jeju", directChildFolderPath("Movies/Travel/Jeju", "Movies/Travel"))
        assertNull(directChildFolderPath("Movies/Travel", "Movies/Travel"))
        assertNull(directChildFolderPath("Movies2/Travel", "Movies"))
    }
    @Test fun parentNavigationReturnsToRoot() {
        assertEquals("Movies/Travel", parentFolderPath("Movies/Travel/Jeju"))
        assertEquals("Movies", parentFolderPath("Movies/Travel"))
        assertEquals("", parentFolderPath("Movies"))
        assertEquals("", parentFolderPath(""))
    }
    @Test fun normalizesSlashesAndKeepsHiddenFolders() {
        assertEquals("Movies/.private/Trip", normalizedFolderPath("/Movies//.private/Trip/", "Unknown"))
        assertEquals("Unknown", normalizedFolderPath("///", "Unknown"))
        assertTrue(isWithinFolder("Movies/.private/Trip", "Movies/.private"))
        assertFalse(isWithinFolder("Movies/.private2/Trip", "Movies/.private"))
    }
    @Test fun separatesSameRelativePathAcrossStorageVolumes() {
        val internal = folderPathForVolume("Movies/Travel/", "external_primary", "Unknown")
        val card = folderPathForVolume("Movies/Travel/", "1234-5678", "Unknown")
        assertNotEquals(internal, card)
        assertNull(directChildFolderPath(card, "@external_primary"))
        assertEquals("Internal storage", folderDisplayName("@external_primary", mapOf("external_primary" to "Internal storage"), "External storage"))
        assertEquals("Travel", folderDisplayName(card, emptyMap(), "External storage"))
    }
}
