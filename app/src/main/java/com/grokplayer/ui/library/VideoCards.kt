package com.grokplayer.ui.library

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.memory.MemoryCache
import coil.compose.SubcomposeAsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.grokplayer.R
import com.grokplayer.domain.Bookmark
import com.grokplayer.domain.VideoItem
import com.grokplayer.ui.components.displayTitle
import com.grokplayer.ui.components.resolutionLabel
import com.grokplayer.ui.components.softBreaks
import com.grokplayer.ui.theme.Accent
import com.grokplayer.ui.theme.AccentWarm
import com.grokplayer.ui.theme.GrokShapes
import com.grokplayer.ui.theme.OnVideo
import com.grokplayer.ui.theme.Space
import com.grokplayer.ui.theme.SurfaceInk
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary
import java.util.Locale

/** A video counts as NEW until it is first played, for a week after it was added. */
private const val NEW_WINDOW_SEC = 7L * 24L * 60L * 60L

internal fun isNew(item: VideoItem, bookmark: Bookmark?, nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean =
    bookmark == null && item.dateAddedEpochSec > 0L && nowEpochSec - item.dateAddedEpochSec in 0L..NEW_WINDOW_SEC

@Composable
internal fun rememberVideoImageLoader(): ImageLoader {
    val context = LocalContext.current.applicationContext
    val loader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache { MemoryCache.Builder(context).maxSizeBytes(16 * 1024 * 1024).build() }
            .crossfade(false)
            .build()
    }
    DisposableEffect(loader) {
        onDispose { loader.shutdown() }
    }
    return loader
}

@Composable
internal fun VideoGrid(
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    onPlay: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    showFolder: Boolean = true,
    header: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier) {
        // Compact phone 2 · medium (unfolded portrait / small tablet) 3 · expanded 4 · very wide 5.
        val columns = when {
            maxWidth >= 1100.dp -> 5
            maxWidth >= 840.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Space.l, end = Space.l, top = Space.xs, bottom = Space.xl),
            horizontalArrangement = Arrangement.spacedBy(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            header?.let { content ->
                item(key = "header", span = { GridItemSpan(maxLineSpan) }) { content() }
            }
            itemsIndexed(
                items = videos,
                key = { index, item -> "$index:${item.id}:${item.uri}" },
            ) { index, item ->
                VideoGridItem(
                    item = item,
                    bookmark = bookmarks[item.uri.toString()],
                    imageLoader = imageLoader,
                    showFolder = showFolder,
                    onClick = { onPlay(index) },
                )
            }
        }
    }
}

@Composable
internal fun VideoList(
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
    showFolder: Boolean = true,
    onPlay: (index: Int) -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = wideListPadding(maxWidth),
        ) {
            header?.let { content ->
                item(key = "header") { content() }
            }
            itemsIndexed(
                items = videos,
                key = { index, item -> "$index:${item.id}:${item.uri}" },
            ) { index, item ->
                VideoListRow(
                    item = item,
                    bookmark = bookmarks[item.uri.toString()],
                    imageLoader = imageLoader,
                    showFolder = showFolder,
                    onClick = { onPlay(index) },
                )
            }
        }
    }
}

@Composable
internal fun VideoListRow(
    item: VideoItem,
    bookmark: Bookmark?,
    imageLoader: ImageLoader,
    showFolder: Boolean,
    onClick: () -> Unit,
    indent: Dp = 0.dp,
) {
    val selection = LocalVideoSelection.current
    MediaRow(
        title = videoTitle(item),
        meta = videoMeta(item, showFolder),
        onClick = if (selection?.active == true) { { selection.toggle(item) } } else onClick,
        onLongClick = selection?.let { { it.toggle(item) } },
        indent = indent,
        thumbnailWidth = 120.dp,
        thumbnailHeight = 68.dp,
        thumbnail = {
            VideoThumbnail(uri = item.uri, imageLoader = imageLoader, modifier = Modifier.fillMaxSize())
            VideoBadges(item, bookmark)
            SelectionMark(item)
        },
    )
}

/**
 * The one list row used for videos and folders: thumbnail slot, two-line title, one meta
 * line and an optional trailing slot (NEW pill, chevron).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaRow(
    title: String,
    meta: String?,
    onClick: () -> Unit,
    thumbnailWidth: Dp,
    thumbnailHeight: Dp,
    thumbnail: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    indent: Dp = 0.dp,
    titleLines: Int = 2,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .combinedClickable(onLongClick = onLongClick, onClick = onClick)
            .padding(start = Space.l + indent, end = Space.s, top = Space.s, bottom = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Box(
            modifier = Modifier
                .width(thumbnailWidth)
                .height(thumbnailHeight)
                .clip(GrokShapes.thumb),
            content = thumbnail,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                style = if (titleLines == 1) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (!meta.isNullOrBlank()) {
                Text(
                    text = meta,
                    color = TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

/** 16dp gutters on phones; on wide screens center rows in an 840dp column. */
private fun wideListPadding(maxWidth: Dp): PaddingValues {
    val side = if (maxWidth > 872.dp) (maxWidth - 840.dp) / 2 else 0.dp
    return PaddingValues(horizontal = side, vertical = Space.xs)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoGridItem(
    item: VideoItem,
    bookmark: Bookmark?,
    imageLoader: ImageLoader,
    showFolder: Boolean,
    onClick: () -> Unit,
) {
    val selection = LocalVideoSelection.current
    // Flat item: the thumbnail carries the shape; no filled card behind the text.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(GrokShapes.thumb)
            .combinedClickable(
                onLongClick = selection?.let { { it.toggle(item) } },
                onClick = if (selection?.active == true) { { selection.toggle(item) } } else onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(GrokShapes.thumb),
        ) {
            VideoThumbnail(uri = item.uri, imageLoader = imageLoader, modifier = Modifier.fillMaxSize())
            VideoBadges(item, bookmark)
            SelectionMark(item)
        }
        Text(
            text = videoTitle(item),
            color = TextPrimary,
            style = MaterialTheme.typography.titleSmall,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Space.s),
        )
        videoMeta(item, showFolder)?.let { meta ->
            Text(
                text = meta,
                color = TextMuted,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Duration badge, NEW dot and resume line — one spec for grid and list thumbnails. */
@Composable
private fun BoxScope.VideoBadges(item: VideoItem, bookmark: Bookmark?) {
    if (item.durationMs > 0L) {
        Text(
            text = formatDuration(item.durationMs),
            color = OnVideo.content,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(Space.xs)
                .clip(GrokShapes.badge)
                .background(OnVideo.badge)
                .padding(horizontal = Space.xs),
        )
    }
    if (isNew(item, bookmark)) {
        val label = stringResource(R.string.lib_new)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(Space.s)
                .size(Space.s)
                .clip(CircleShape)
                .background(AccentWarm)
                .semantics { contentDescription = label },
        )
    }
    resumeFraction(item, bookmark)?.let { fraction ->
        val label = stringResource(R.string.lib_resume)
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(3.dp)
                .background(OnVideo.track)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(3.dp)
                    .background(Accent),
            )
        }
    }
}

@Composable
internal fun videoTitle(item: VideoItem): String =
    softBreaks(displayTitle(item.displayName.ifBlank { stringResource(R.string.lib_opened_file) }))

/** "Movies · 1080p · 98 MB" — folder only where it adds information, parts only when known. */
@Composable
internal fun videoMeta(item: VideoItem, showFolder: Boolean): String? {
    val context = LocalContext.current
    val unknown = stringResource(R.string.lib_unknown_folder)
    val parts = buildList {
        if (showFolder) add(folderLabel(item.bucketId, item.bucketDisplayName, unknown))
        resolutionLabel(item.width, item.height)?.let { add(it) }
        if (item.sizeBytes > 0L) add(Formatter.formatShortFileSize(context, item.sizeBytes))
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
internal fun VideoThumbnail(
    uri: Uri?,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val preview = stringResource(R.string.lib_cd_thumbnail)
    Box(
        modifier = modifier.background(SurfaceInk),
        contentAlignment = Alignment.Center,
    ) {
        if (uri == null) {
            Icon(
                imageVector = Icons.Filled.Movie,
                contentDescription = preview,
                tint = TextMuted,
            )
        } else {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(uri)
                    .videoFrameMillis(1000)
                    .crossfade(false)
                    .build(),
                contentDescription = preview,
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                error = {
                    Icon(
                        imageVector = Icons.Filled.Movie,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.align(Alignment.Center),
                    )
                },
            )
        }
    }
}

internal fun folderLabel(bucketId: String, name: String, unknownLabel: String): String {
    if (bucketId == "unknown" || name.isBlank() || name == "Unknown") return unknownLabel
    return name
}

internal fun resumeFraction(item: VideoItem, bookmark: Bookmark?): Float? {
    if (bookmark == null) return null
    val duration = when {
        item.durationMs > 0L -> item.durationMs
        bookmark.durationMs > 0L -> bookmark.durationMs
        else -> 0L
    }
    if (duration <= 0L) return null
    return (bookmark.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
}

internal fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
