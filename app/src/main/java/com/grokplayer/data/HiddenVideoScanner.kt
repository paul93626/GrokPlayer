package com.grokplayer.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.webkit.MimeTypeMap
import com.grokplayer.domain.VideoItem
import java.io.File
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Videos MediaStore never indexes: anything under a folder whose name starts with '.'
 * or that holds a `.nomedia` file, plus dot-named video files. Reading them needs direct
 * file access (Android 11+: "All files access"; older: the storage read permission).
 */
internal fun canScanHiddenFolders(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

/** Hidden videos on every mounted volume, minus the ones [known] (from MediaStore) already has. */
suspend fun loadHiddenVideos(context: Context, known: List<VideoItem>): List<VideoItem> = withContext(Dispatchers.IO) {
    if (!canScanHiddenFolders()) return@withContext emptyList()
    val knownKeys = known.mapTo(HashSet()) { "${it.storageVolume}/${it.relativePath}${it.displayName}".lowercase(Locale.ROOT) }
    val cancellation = currentCoroutineContext()
    val found = storageRoots(context).flatMap { root ->
        cancellation.ensureActive()
        val volume = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.getSystemService(StorageManager::class.java)?.getStorageVolume(root)?.mediaStoreVolumeName
        } else null
        val volumeName = volume ?: "external_primary"
        findHiddenVideos(root, checkActive = { cancellation.ensureActive() })
            .filter { "$volumeName/${relativeDir(root, it)}${it.name}".lowercase(Locale.ROOT) !in knownKeys }
            .map { Triple(root, it, volumeName) }
    }
    // Metadata is one MediaMetadataRetriever per file; run a few at once and cache by path+mtime.
    val io = Dispatchers.IO.limitedParallelism(4)
    val videos = ArrayList<VideoItem>(found.size)
    for (offset in found.indices step 4) {
        val batch = found.subList(offset, minOf(offset + 4, found.size))
        cancellation.ensureActive()
        videos += coroutineScope {
            batch.map { (root, file, volume) -> async(io) {
                currentCoroutineContext().ensureActive()
                toVideoItem(root, file, volume)
            } }.awaitAll()
        }
    }
    videos
}

/** Pure file walk (unit-tested): video files that MediaStore treats as hidden, below [root]. */
internal fun findHiddenVideos(root: File, maxDepth: Int = 16, checkActive: () -> Unit = {}): List<File> {
    val out = ArrayList<File>()
    fun walk(dir: File, parentHidden: Boolean, depth: Int) {
        checkActive()
        val children = dir.listFiles() ?: return
        val hidden = parentHidden ||
            (depth > 0 && dir.name.startsWith('.')) ||
            children.any { it.name.equals(".nomedia", ignoreCase = true) }
        for (child in children) {
            checkActive()
            if (child.isDirectory) {
                // Android/data and Android/obb are app-private and unreadable even with All files access.
                if (depth == 1 && dir.name == "Android" && (child.name == "data" || child.name == "obb")) continue
                if (depth < maxDepth) walk(child, hidden, depth + 1)
            } else if ((hidden || child.name.startsWith('.')) && child.extension.lowercase(Locale.ROOT) in VideoExtensions) {
                out += child
            }
        }
    }
    walk(root, parentHidden = false, depth = 0)
    return out
}

private fun storageRoots(context: Context): List<File> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val manager = context.getSystemService(StorageManager::class.java)
        val volumes = manager?.storageVolumes?.mapNotNull { it.directory }.orEmpty()
        if (volumes.isNotEmpty()) return volumes
    }
    @Suppress("DEPRECATION")
    return listOf(Environment.getExternalStorageDirectory())
}

private fun relativeDir(root: File, file: File): String {
    val parent = file.parentFile ?: return ""
    val relative = parent.path.removePrefix(root.path).trimStart('/')
    return if (relative.isEmpty()) "" else "$relative/"
}

private data class Meta(val durationMs: Long, val width: Int, val height: Int)

private val metaCache = object : LinkedHashMap<String, Meta>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Meta>?): Boolean = size > 256
}

private fun toVideoItem(root: File, file: File, volume: String): VideoItem {
    val modified = file.lastModified()
    val size = file.length()
    val cacheKey = "${file.path}|$modified|$size"
    val meta = synchronized(metaCache) { metaCache[cacheKey] } ?: readMeta(file)?.also {
        synchronized(metaCache) { metaCache[cacheKey] = it }
    } ?: Meta(0L, 0, 0)
    val parent = file.parentFile
    val parentPath = parent?.path.orEmpty()
    return VideoItem(
        // Negative ids never collide with MediaStore's positive row ids.
        id = -1L - (file.path.hashCode().toLong() and 0x7FFFFFFFL),
        uri = Uri.fromFile(file),
        displayName = file.name,
        durationMs = meta.durationMs,
        width = meta.width,
        height = meta.height,
        sizeBytes = size,
        dateAddedEpochSec = modified / 1000L,
        // Same bucket id MediaStore derives (hash of the lowercased folder path, API 29+),
        // so a hidden file in an ordinary folder joins that folder instead of splitting it.
        bucketId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            parentPath.lowercase(Locale.ROOT).hashCode().toString()
        } else {
            parentPath
        },
        bucketDisplayName = parent?.name.orEmpty(),
        mimeType = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase(Locale.ROOT)) ?: "video/*",
        relativePath = relativeDir(root, file),
        storageVolume = volume,
    )
}

private fun readMeta(file: File): Meta? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.path)
        fun int(key: Int) = retriever.extractMetadata(key)?.toIntOrNull() ?: 0
        val rotation = int(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
        val w = int(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        val h = int(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        Meta(
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
            width = if (rotation % 180 != 0) h else w,
            height = if (rotation % 180 != 0) w else h,
        )
    } catch (_: RuntimeException) {
        null // A temporary read failure must be retryable on the next refresh.
    } finally {
        runCatching { retriever.release() }
    }
}

private val VideoExtensions = setOf(
    "mp4", "m4v", "mkv", "webm", "mov", "avi", "wmv", "flv", "3gp", "3g2", "ts", "m2ts", "mts", "mpg", "mpeg", "ogv",
)
