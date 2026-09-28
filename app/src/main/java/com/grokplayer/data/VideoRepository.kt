package com.grokplayer.data

import com.grokplayer.domain.Bookmark
import com.grokplayer.domain.VideoFolder
import com.grokplayer.domain.VideoItem
import kotlinx.coroutines.flow.Flow

/**
 * Library + resume contract. Do not change this interface.
 * The MediaStore implementation lives in [MediaStoreVideoRepository].
 */
interface VideoRepository {
    suspend fun loadVideos(): List<VideoItem>
    suspend fun loadFolders(): List<VideoFolder>
    fun bookmarks(): Flow<Map<String, Bookmark>>
    suspend fun saveBookmark(uri: String, positionMs: Long, durationMs: Long)
    suspend fun bookmarkFor(uri: String): Bookmark?
}
