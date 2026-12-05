package com.grokplayer.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.grokplayer.domain.Bookmark
import com.grokplayer.domain.VideoFolder
import com.grokplayer.domain.VideoItem
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Resume map only. Never use the "user_prefs" store. */
private val Context.playbackBookmarksStore by preferencesDataStore(name = "playback_bookmarks")

private val bookmarkMapKey = stringPreferencesKey("map")
private val corruptBookmarkKey = stringPreferencesKey("map_corrupt_backup")

class MediaStoreVideoRepository(
    private val context: Context,
) : VideoRepository {
    private val store = context.playbackBookmarksStore

    override suspend fun loadVideos(): List<VideoItem> = withContext(Dispatchers.IO) {
        val collection = videoCollection()
        val projection = videoProjection()
        val cursor = openCursor(collection, projection) ?: return@withContext emptyList()
        cursor.use { readCursor(it, collection) }
    }

    override suspend fun loadFolders(): List<VideoFolder> {
        return loadVideos()
            .groupBy { video -> video.bucketId.ifBlank { UNKNOWN_BUCKET } }
            .map { (bucketId, items) ->
                val name = items.firstOrNull { it.bucketDisplayName.isNotBlank() }
                    ?.bucketDisplayName
                    ?: UNKNOWN_NAME
                VideoFolder(
                    bucketId = bucketId,
                    name = name,
                    count = items.size,
                    thumbnailUri = items.firstOrNull()?.uri,
                )
            }
    }

    override fun bookmarks(): Flow<Map<String, Bookmark>> {
        return store.data
            .map { prefs -> decodeBookmarks(prefs[bookmarkMapKey]) }
            .catch { _ -> emit(emptyMap()) }
            .distinctUntilChanged()
    }

    override suspend fun saveBookmark(uri: String, positionMs: Long, durationMs: Long) {
        val updatedAt = System.currentTimeMillis()
        var recovered = false
        store.edit { prefs ->
            val raw = prefs[bookmarkMapKey]
            val parsed = runCatching { parseBookmarks(raw) }
            if (parsed.isFailure && !raw.isNullOrBlank()) {
                // Never overwrite a different quarantined original. Stop saving until recovery.
                val previous = prefs[corruptBookmarkKey]
                prefs[corruptBookmarkKey] = preserveCorruptBookmark(previous, raw)
                recovered = true
            }
            val next = parsed.getOrDefault(emptyMap()).toMutableMap()
            next[uri] = Bookmark(
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAtEpochMs = updatedAt,
            )
            prefs[bookmarkMapKey] = encodeBookmarks(next)
        }
        if (recovered) throw BookmarkRecoveryNotice()
    }

    override suspend fun bookmarkFor(uri: String): Bookmark? {
        val raw = try {
            store.data.first()[bookmarkMapKey]
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        return decodeBookmarks(raw)[uri]
    }

    private fun videoCollection(): Uri {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
    }

    private fun videoProjection(): Array<String> {
        return buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.BUCKET_ID)
                add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Video.Media.RELATIVE_PATH)
                add(MediaStore.Video.Media.VOLUME_NAME)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Video.Media.DATA)
            }
        }.toTypedArray()
    }

    private fun openCursor(collection: Uri, projection: Array<String>): Cursor? {
        val resolver = context.contentResolver
        val newestFirst = "${MediaStore.Video.Media.DATE_ADDED} DESC"
        queryOrNull(resolver, collection, projection, newestFirst)?.let { return it }
        queryOrNull(resolver, collection, projection, null)?.let { return it }
        val minimal = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
        )
        return queryOrNull(resolver, collection, minimal, null)
    }

    private fun readCursor(cursor: Cursor, collection: Uri): List<VideoItem> {
        val idIndex = cursor.getColumnIndex(MediaStore.Video.Media._ID)
        val nameIndex = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
        val durationIndex = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
        val widthIndex = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
        val heightIndex = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
        val sizeIndex = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
        val dateIndex = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
        val mimeIndex = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
        val bucketIdIndex: Int
        val bucketNameIndex: Int
        val dataIndex: Int
        val relativeIndex: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            bucketIdIndex = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
            bucketNameIndex = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            relativeIndex = cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
            dataIndex = -1
        } else {
            bucketIdIndex = -1
            bucketNameIndex = -1
            relativeIndex = -1
            @Suppress("DEPRECATION")
            dataIndex = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
        }
        val volumeIndex = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) cursor.getColumnIndex(MediaStore.Video.Media.VOLUME_NAME) else -1
        val videos = ArrayList<VideoItem>()
        while (cursor.moveToNext()) {
            val id = cursor.longOr(idIndex)
            val bucket = resolveBucket(cursor, bucketIdIndex, bucketNameIndex, dataIndex)
            val relative = when {
                relativeIndex >= 0 -> cursor.stringOr(relativeIndex)
                dataIndex >= 0 -> parentRelative(cursor.stringOr(dataIndex))
                else -> ""
            }
            videos += VideoItem(
                id = id,
                uri = ContentUris.withAppendedId(collection, id),
                displayName = cursor.stringOr(nameIndex),
                durationMs = cursor.longOr(durationIndex).coerceAtLeast(0L),
                width = cursor.intOr(widthIndex).coerceAtLeast(0),
                height = cursor.intOr(heightIndex).coerceAtLeast(0),
                sizeBytes = cursor.longOr(sizeIndex).coerceAtLeast(0L),
                dateAddedEpochSec = cursor.longOr(dateIndex).coerceAtLeast(0L),
                bucketId = bucket.id,
                bucketDisplayName = bucket.name,
                mimeType = cursor.stringOr(mimeIndex).ifBlank { "video/*" },
                relativePath = relative,
                storageVolume = cursor.stringOr(volumeIndex).ifBlank { "external_primary" },
            )
        }
        return videos
    }

    private fun resolveBucket(
        cursor: Cursor,
        bucketIdIndex: Int,
        bucketNameIndex: Int,
        dataIndex: Int,
    ): BucketParts {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return BucketParts(
                id = cursor.stringOr(bucketIdIndex).ifBlank { UNKNOWN_BUCKET },
                name = cursor.stringOr(bucketNameIndex),
            )
        }
        return bucketFromPath(cursor.stringOr(dataIndex))
    }
}

fun createVideoRepository(context: Context): VideoRepository =
    MediaStoreVideoRepository(context.applicationContext)

private data class BucketParts(
    val id: String,
    val name: String,
)

private fun parentRelative(path: String): String {
    if (path.isBlank()) return ""
    val file = File(path)
    val parent = file.parent ?: return ""
    val marker = parent.indexOf("/DCIM/")
        .takeIf { it >= 0 }
        ?: parent.indexOf("/Movies/")
            .takeIf { it >= 0 }
            ?: parent.indexOf("/Download/")
    val relative = if (marker != null && marker + 1 < parent.length) parent.substring(marker + 1) else file.parentFile?.name.orEmpty()
    return if (relative.endsWith("/")) relative else "$relative/"
}

private fun bucketFromPath(path: String): BucketParts {
    if (path.isBlank()) return BucketParts(UNKNOWN_BUCKET, UNKNOWN_NAME)
    val parent = File(path).parentFile ?: return BucketParts(UNKNOWN_BUCKET, UNKNOWN_NAME)
    return BucketParts(
        id = parent.absolutePath.ifBlank { UNKNOWN_BUCKET },
        name = parent.name.ifBlank { UNKNOWN_NAME },
    )
}

private fun queryOrNull(
    resolver: ContentResolver,
    collection: Uri,
    projection: Array<String>,
    sort: String?,
): Cursor? {
    return try {
        resolver.query(collection, projection, null, null, sort)
    } catch (security: SecurityException) {
        throw security
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: RuntimeException) {
        null
    }
}

private fun Cursor.longOr(index: Int): Long {
    if (index < 0 || isNull(index)) return 0L
    return try {
        getLong(index)
    } catch (_: RuntimeException) {
        0L
    }
}

private fun Cursor.intOr(index: Int): Int {
    if (index < 0 || isNull(index)) return 0
    return try {
        getInt(index)
    } catch (_: RuntimeException) {
        try {
            getLong(index).toInt()
        } catch (_: RuntimeException) {
            0
        }
    }
}

private fun Cursor.stringOr(index: Int): String {
    if (index < 0 || isNull(index)) return ""
    return try {
        getString(index) ?: ""
    } catch (_: RuntimeException) {
        try {
            getLong(index).toString()
        } catch (_: RuntimeException) {
            ""
        }
    }
}

private fun decodeBookmarks(raw: String?): Map<String, Bookmark> =
    runCatching { parseBookmarks(raw) }.getOrDefault(emptyMap())

internal fun parseBookmarks(raw: String?): Map<String, Bookmark> {
    if (raw.isNullOrBlank()) return emptyMap()
    val root = JSONObject(raw)
    val out = LinkedHashMap<String, Bookmark>(root.length())
    val keys = root.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        require(key.isNotBlank()) { "Empty bookmark URI" }
        val entry = root.getJSONObject(key)
        val position = bookmarkNumber(entry.get("p"))
        val duration = bookmarkNumber(entry.get("d"))
        val updated = bookmarkNumber(entry.get("t"))
        require(position >= 0 && duration >= 0 && updated >= 0) { "Invalid bookmark fields" }
        out[key] = Bookmark(positionMs = position, durationMs = duration, updatedAtEpochMs = updated)
    }
    return out
}

private fun encodeBookmarks(bookmarks: Map<String, Bookmark>): String {
    val root = JSONObject()
    for ((uri, bookmark) in bookmarks) {
        val entry = JSONObject()
        entry.put("p", bookmark.positionMs)
        entry.put("d", bookmark.durationMs)
        entry.put("t", bookmark.updatedAtEpochMs)
        root.put(uri, entry)
    }
    return root.toString()
}

private const val UNKNOWN_BUCKET = "unknown"
private const val UNKNOWN_NAME = "Unknown"

