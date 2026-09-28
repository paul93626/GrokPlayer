package com.grokplayer.ui.library

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.grokplayer.R
import com.grokplayer.domain.Bookmark
import com.grokplayer.domain.VideoItem
import com.grokplayer.ui.theme.Accent
import com.grokplayer.ui.theme.AccentWarm
import com.grokplayer.ui.theme.GrokShapes
import com.grokplayer.ui.theme.OnAccentWarm
import com.grokplayer.ui.theme.OnVideo
import com.grokplayer.ui.theme.Space
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary

internal enum class LibraryTab {
    Folders,
    Videos,
}

/** One folder (MediaStore bucket) with its videos, as the Folders tab lists it. */
internal class FolderGroup(val id: String, val name: String, val items: List<VideoItem>)

@Composable
internal fun folderGroups(videos: List<VideoItem>): List<FolderGroup> {
    val unknown = stringResource(R.string.lib_unknown_folder)
    return remember(videos, unknown) {
        videos.groupBy { it.bucketId.ifBlank { "unknown" } }
            .map { (id, items) ->
                val name = items.firstOrNull { it.bucketDisplayName.isNotBlank() }?.bucketDisplayName ?: unknown
                FolderGroup(id, folderLabel(id, name, unknown), items)
            }
            .sortedBy { it.name.lowercase() }
    }
}

@Composable
internal fun LibraryBrowser(
    tab: LibraryTab,
    grid: Boolean,
    showPaths: Boolean,
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    openFolderId: String?,
    onOpenFolder: (String?) -> Unit,
    onPlay: (queue: List<VideoItem>, index: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        when {
            tab == LibraryTab.Videos -> VideoCollection(grid, videos, bookmarks, imageLoader, showFolder = true) { onPlay(videos, it) }
            showPaths -> FolderTree(videos, bookmarks, imageLoader, onPlay)
            else -> FolderBrowser(grid, videos, bookmarks, imageLoader, openFolderId, onOpenFolder, onPlay)
        }
    }
}

@Composable
private fun VideoCollection(
    grid: Boolean,
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    showFolder: Boolean,
    onPlay: (Int) -> Unit,
) {
    if (grid) {
        VideoGrid(videos, bookmarks, imageLoader, onPlay, Modifier.fillMaxSize(), showFolder = showFolder)
    } else {
        VideoList(videos, bookmarks, imageLoader, Modifier.fillMaxSize(), showFolder = showFolder, onPlay = onPlay)
    }
}

/** Folder list; tapping a folder drills in, system back returns to the list. */
@Composable
private fun FolderBrowser(
    grid: Boolean,
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    openId: String?,
    onOpen: (String?) -> Unit,
    onPlay: (queue: List<VideoItem>, index: Int) -> Unit,
) {
    val groups = folderGroups(videos)
    val open = groups.firstOrNull { it.id == openId }
    BackHandler(enabled = open != null) { onOpen(null) }
    if (open == null) {
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = Space.xs)) {
            items(groups, key = { it.id }) { group ->
                FolderRow(group, bookmarks, imageLoader) { onOpen(group.id) }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(start = Space.xs, end = Space.l),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onOpen(null) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.lib_back), tint = TextPrimary)
                }
                Text(
                    text = open.name,
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Box(Modifier.weight(1f)) {
                VideoCollection(grid, open.items, bookmarks, imageLoader, showFolder = false) { index -> onPlay(open.items, index) }
            }
        }
    }
}

@Composable
private fun FolderRow(
    group: FolderGroup,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val size = group.items.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    val count = pluralStringResource(R.plurals.lib_folder_count, group.items.size, group.items.size)
    val meta = if (size > 0L) "$count · ${Formatter.formatShortFileSize(context, size)}" else count
    val newCount = group.items.count { isNew(it, bookmarks[it.uri.toString()]) }
    val cover = group.items.maxByOrNull { it.dateAddedEpochSec }
    MediaRow(
        title = group.name,
        meta = meta,
        onClick = onClick,
        thumbnailWidth = 72.dp,
        thumbnailHeight = 44.dp,
        titleLines = 1,
        thumbnail = {
            VideoThumbnail(uri = cover?.uri, imageLoader = imageLoader, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(Space.xs)
                    .size(18.dp)
                    .clip(GrokShapes.badge)
                    .background(OnVideo.badge),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = OnVideo.content, modifier = Modifier.size(12.dp))
            }
        },
        trailing = {
            if (newCount > 0) {
                Text(
                    text = stringResource(R.string.lib_new_count, newCount),
                    color = OnAccentWarm,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .clip(GrokShapes.card)
                        .background(AccentWarm)
                        .padding(horizontal = Space.s),
                )
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextMuted)
        },
    )
}

@Composable
private fun FolderTree(
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    onPlay: (queue: List<VideoItem>, index: Int) -> Unit,
) {
    val unknown = stringResource(R.string.lib_unknown_folder)
    val roots = remember(videos, unknown) { buildFolderTree(videos, unknown) }
    var expandedRaw by rememberSaveable { mutableStateOf("") }
    val expanded = expandedRaw.split('\n').filter { it.isNotEmpty() }.toSet()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = Space.xs),
    ) {
        items(flattenTree(roots, expanded), key = { it.key }) { row ->
            when (row) {
                is TreeRow.Folder -> TreeFolderRow(
                    name = row.name,
                    count = row.count,
                    depth = row.depth,
                    expanded = row.path in expanded,
                    onClick = {
                        expandedRaw = if (row.path in expanded) {
                            expanded.filterNot { it == row.path }.joinToString("\n")
                        } else {
                            (expanded + row.path).joinToString("\n")
                        }
                    },
                )
                is TreeRow.Video -> VideoListRow(
                    item = row.item,
                    bookmark = bookmarks[row.item.uri.toString()],
                    imageLoader = imageLoader,
                    showFolder = false,
                    indent = (row.depth * 16).dp,
                    onClick = { onPlay(row.siblings, row.index) },
                )
            }
        }
    }
}

private sealed class TreeRow {
    abstract val key: String

    data class Folder(
        val path: String,
        val name: String,
        val count: Int,
        val depth: Int,
    ) : TreeRow() {
        override val key: String = "dir:$path"
    }

    data class Video(
        val item: VideoItem,
        val siblings: List<VideoItem>,
        val index: Int,
        val depth: Int,
    ) : TreeRow() {
        override val key: String = "vid:${item.uri}"
    }
}

private class TreeFolder(
    val path: String,
    val name: String,
    val children: LinkedHashMap<String, TreeFolder> = linkedMapOf(),
    val videos: MutableList<VideoItem> = mutableListOf(),
)

private fun buildFolderTree(videos: List<VideoItem>, unknown: String): List<TreeFolder> {
    val roots = linkedMapOf<String, TreeFolder>()
    videos.forEach { item ->
        val segments = pathSegments(item, unknown)
        var map = roots
        var path = ""
        var node: TreeFolder? = null
        segments.forEach { segment ->
            path = if (path.isEmpty()) segment else "$path/$segment"
            val folder = map.getOrPut(segment) { TreeFolder(path, segment) }
            node = folder
            map = folder.children
        }
        node?.videos?.add(item)
    }
    return roots.values.toList()
}

private fun pathSegments(item: VideoItem, unknown: String): List<String> {
    val relative = item.relativePath.trim().trim('/')
    val fromPath = relative.split('/').filter { it.isNotBlank() }
    if (fromPath.isNotEmpty()) return fromPath
    val bucket = folderLabel(item.bucketId, item.bucketDisplayName, unknown)
    return listOf(bucket)
}

private fun flattenTree(nodes: List<TreeFolder>, expanded: Set<String>, depth: Int = 0): List<TreeRow> {
    val rows = ArrayList<TreeRow>()
    nodes.sortedBy { it.name.lowercase() }.forEach { node ->
        val count = videoCount(node)
        rows += TreeRow.Folder(node.path, node.name, count, depth)
        if (node.path in expanded) {
            rows += flattenTree(node.children.values.toList(), expanded, depth + 1)
            node.videos.forEachIndexed { index, item ->
                rows += TreeRow.Video(item, node.videos.toList(), index, depth + 1)
            }
        }
    }
    return rows
}

private fun videoCount(node: TreeFolder): Int {
    return node.videos.size + node.children.values.sumOf { videoCount(it) }
}

@Composable
private fun TreeFolderRow(
    name: String,
    count: Int,
    depth: Int,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(start = Space.l + (depth * 16).dp, end = Space.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (expanded) Icons.Filled.ExpandMore else Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(20.dp),
        )
        Icon(
            imageVector = Icons.Filled.Folder,
            contentDescription = null,
            tint = Accent,
            modifier = Modifier
                .padding(start = Space.s)
                .size(24.dp),
        )
        Text(
            text = name,
            color = TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = Space.m)
                .weight(1f),
        )
        Text(
            text = pluralStringResource(R.plurals.lib_folder_count, count, count),
            color = TextMuted,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
