package com.grokplayer.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.SystemClock
import androidx.core.graphics.scale
import androidx.core.net.toUri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Scrub positions are rounded to this step, so one drag does not decode a frame per pixel. */
private const val THUMB_STEP_MS = 250L

/** The exact (slow) frame is decoded only after the finger has rested this long. */
private const val EXACT_AFTER_REST_MS = 150L

/**
 * Decodes preview frames for the seek overlay with [MediaMetadataRetriever].
 *
 * The retriever is not thread-safe and its calls block, so everything runs on one
 * serial IO lane. Only local media (file / content) is supported: a network source
 * would re-download around every seek target.
 */
internal class SeekThumbnailLoader(context: Context) {
    private val appContext = context.applicationContext
    private val lane = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + lane)

    // Touched only on [lane].
    private var retriever: MediaMetadataRetriever? = null
    private var openedUri: String? = null
    private var failedUri: String? = null
    private var retryAfter = 0L
    @Volatile private var closed = false
    private data class Key(val uri: String, val position: Long, val size: Int)
    private val cache = object : LruCache<Key, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap): Int = value.allocationByteCount
    }

    fun supports(uri: String?): Boolean {
        if (uri.isNullOrBlank()) return false
        val scheme = uri.toUri().scheme?.lowercase()
        return scheme == null || scheme == "file" || scheme == "content" || scheme == "android.resource"
    }

    /**
     * The frame at [positionMs] scaled to fit [maxPx], or null if it cannot be decoded.
     * [exact] decodes forward from the previous keyframe to the precise frame (slower);
     * otherwise the nearest keyframe is returned (fast). Only exact frames are cached.
     */
    suspend fun frameAt(uri: String, positionMs: Long, maxPx: Int, exact: Boolean): Bitmap? = withContext(lane) {
        if (closed || (uri == failedUri && SystemClock.elapsedRealtime() < retryAfter)) return@withContext null
        val size = maxPx.coerceIn(1, 1024)
        val key = Key(uri, positionMs, size)
        cache.get(key)?.let { return@withContext it }
        val source = open(uri) ?: return@withContext null
        val timeUs = positionMs.coerceAtLeast(0L) * 1_000L
        val option = if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        val frame = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                source.getScaledFrameAtTime(timeUs, option, size, size)
            } else {
                source.getFrameAtTime(timeUs, option)?.let { scaleToFit(it, size) }
            }
        } catch (_: RuntimeException) {
            null
        }
        if (exact && frame != null) {
            cache.put(key, frame)
            while (cache.snapshot().size > 32) cache.remove(cache.snapshot().keys.first())
        }
        frame
    }

    /** True when the exact frame for [positionMs] is already cached, so the fast pass can be skipped. */
    suspend fun hasExact(uri: String, positionMs: Long, maxPx: Int): Boolean = withContext(lane) {
        !closed && cache.get(Key(uri, positionMs, maxPx.coerceIn(1, 1024))) != null
    }

    fun close() {
        closed = true
        scope.launch {
            releaseRetriever()
            cache.evictAll()
        }
    }

    private fun open(uri: String): MediaMetadataRetriever? {
        if (uri == openedUri) return retriever
        releaseRetriever()
        cache.evictAll()
        val created = MediaMetadataRetriever()
        return try {
            created.setDataSource(appContext, uri.toUri())
            retriever = created
            openedUri = uri
            failedUri = null
            retryAfter = 0L
            created
        } catch (_: RuntimeException) {
            // IllegalArgumentException / SecurityException (lost URI grant) / unsupported container.
            runCatching { created.release() }
            failedUri = uri
            retryAfter = SystemClock.elapsedRealtime() + 5_000L
            null
        }
    }

    private fun releaseRetriever() {
        retriever?.let { runCatching { it.release() } }
        retriever = null
        openedUri = null
    }

    private fun scaleToFit(source: Bitmap, maxPx: Int): Bitmap {
        val scale = maxPx.toFloat() / maxOf(source.width, source.height)
        if (scale >= 1f) return source
        val scaled = source.scale(
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
        )
        if (scaled !== source) source.recycle()
        return scaled
    }
}

/**
 * The preview frame for [positionMs] while [active] (scrubbing). Keeps showing the last
 * decoded frame until the next one is ready, and returns null for media it cannot preview.
 */
@Composable
internal fun rememberSeekThumbnail(uri: String?, positionMs: Long, active: Boolean, maxSize: Dp): ImageBitmap? {
    val context = LocalContext.current
    val loader = remember { SeekThumbnailLoader(context) }
    DisposableEffect(loader) { onDispose { loader.close() } }
    val maxPx = with(LocalDensity.current) { maxSize.roundToPx() }
    var image by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    val position by rememberUpdatedState(positionMs)
    LaunchedEffect(uri, active, maxPx) {
        if (!active || !loader.supports(uri)) {
            image = null
            return@LaunchedEffect
        }
        val source = uri!!
        val steps = snapshotFlow { position / THUMB_STEP_MS }.distinctUntilChanged()
        // Exact frame only once the finger rests; a newer step cancels the wait.
        launch {
            steps.collectLatest { step ->
                delay(EXACT_AFTER_REST_MS)
                loader.frameAt(source, step * THUMB_STEP_MS, maxPx, exact = true)?.let { image = it.asImageBitmap() }
            }
        }
        // Fast keyframe pass: conflate instead of cancelling, so a decode that is already
        // running always lands on screen and the next one starts at the newest position.
        // (collectLatest here dropped every result while the finger kept moving.)
        steps.conflate().collect { step ->
            val target = step * THUMB_STEP_MS
            val exact = loader.hasExact(source, target, maxPx)
            loader.frameAt(source, target, maxPx, exact = exact)?.let { image = it.asImageBitmap() }
        }
    }
    return if (active && loader.supports(uri)) image else null
}

