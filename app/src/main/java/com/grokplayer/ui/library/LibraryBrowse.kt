package com.grokplayer.ui.library

import android.text.format.Formatter
import android.os.Build
import android.os.storage.StorageManager
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import com.grokplayer.ui.theme.SurfaceHigh
import com.grokplayer.ui.theme.SurfaceInk
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import com.grokplayer.ui.theme.Space
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary

internal enum class LibraryTab {
    Folders,
    Videos,
}

/** One full folder path with all descendant videos. */
internal class FolderGroup(val id: String, val name: String, val items: List<VideoItem>) {
    val sortInfo = items.fold(FolderSortInfo(id, name)) { info, item ->
        info.including(item.dateAddedEpochSec, item.durationMs, item.sizeBytes)
    }
}

@Composable
internal fun folderGroups(videos: List<VideoItem>, path: String, sort: LibrarySort, ascending: Boolean): List<FolderGroup> {
    val unknown = stringResource(R.string.lib_unknown_folder)
    val labels = rememberStorageLabels()
    return remember(videos, path, unknown, labels, sort, ascending) {
        val comparator = folderComparator(sort, ascending)
        videos.groupBy { directChildFolderPath(libraryFolderPath(it, unknown), path) }
            .mapNotNull { (id, items) ->
                id?.let { FolderGroup(it, folderDisplayName(it, labels, unknown), items) }
            }
            .sortedWith { left, right -> comparator.compare(left.sortInfo, right.sortInfo) }
    }
}

@Composable
internal fun LibraryBrowser(
    tab: LibraryTab,
    grid: Boolean,
    showPaths: Boolean,
    sort: LibrarySort,
    ascending: Boolean,
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    openFolderId: String?,
    onOpenFolder: (String?) -> Unit,
    onPlay: (queue: List<VideoItem>, index: Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Scrolls above the all-videos grid/list only; folder views ignore it. */
    header: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier) {
        when {
            tab == LibraryTab.Videos -> VideoCollection(grid, videos, bookmarks, imageLoader, showFolder = true, header = header) { onPlay(videos, it) }
            showPaths -> FolderTree(videos, bookmarks, imageLoader, sort, ascending, onPlay)
            maxWidth >= 600.dp -> FolderTwoPane(grid, videos, bookmarks, imageLoader, sort, ascending, openFolderId, onOpenFolder, onPlay)
            else -> FolderBrowser(grid, videos, bookmarks, imageLoader, sort, ascending, openFolderId, onOpenFolder, onPlay)
        }
    }
}

/** Unfolded/tablet: every folder that holds videos on the left, its videos on the right. */
@Composable
private fun FolderTwoPane(
    grid: Boolean,
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    sort: LibrarySort,
    ascending: Boolean,
    openFolderId: String?,
    onOpenFolder: (String?) -> Unit,
    onPlay: (queue: List<VideoItem>, index: Int) -> Unit,
) {
    // The narrow browser scopes the list to its open folder; this layout needs every folder.
    LaunchedEffect(openFolderId) { if (openFolderId != null) onOpenFolder(null) }
    val unknown = stringResource(R.string.lib_unknown_folder)
    val labels = rememberStorageLabels()
    val folders = remember(videos, unknown, labels, sort, ascending) {
        val comparator = folderComparator(sort, ascending)
        videos.groupBy { libraryFolderPath(it, unknown) }
            .map { (path, items) -> FolderGroup(path, folderDisplayName(path, labels, unknown), items) }
            .sortedWith { left, right -> comparator.compare(left.sortInfo, right.sortInfo) }
    }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = folders.firstOrNull { it.id == selectedId } ?: folders.firstOrNull()
    if (selected == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.lib_empty_search), color = TextMuted)
        }
        return
    }
    Row(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(0.42f).fillMaxHeight().background(SurfaceInk),
            contentPadding = PaddingValues(vertical = Space.xs),
        ) {
            items(folders, key = { "pane:${it.id}" }) { group ->
                FolderRow(group, bookmarks, imageLoader, selected = group.id == selected.id) { selectedId = group.id }
            }
        }
        Column(Modifier.weight(0.58f).fillMaxHeight()) {
            val segments = selected.id.split('/').filter { it.isNotEmpty() }
            Text(
                text = segments.indices.joinToString(" / ") { folderDisplayName(segments.take(it + 1).joinToString("/"), labels, unknown) },
                color = TextMuted,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = Space.l, vertical = Space.s),
            )
            Box(Modifier.weight(1f)) {
                VideoCollection(grid, selected.items, bookmarks, imageLoader, showFolder = false) { onPlay(selected.items, it) }
            }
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
    header: (@Composable () -> Unit)? = null,
    onPlay: (Int) -> Unit,
) {
    if (grid) {
        VideoGrid(videos, bookmarks, imageLoader, onPlay, Modifier.fillMaxSize(), showFolder = showFolder, header = header)
    } else {
        VideoList(videos, bookmarks, imageLoader, Modifier.fillMaxSize(), showFolder = showFolder, onPlay = onPlay, header = header)
    }
}

/** Path browsing: direct child folders and the videos stored at the current level. */
@Composable
private fun FolderBrowser(
    grid: Boolean,
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    sort: LibrarySort,
    ascending: Boolean,
    openId: String?,
    onOpen: (String?) -> Unit,
    onPlay: (queue: List<VideoItem>, index: Int) -> Unit,
) {
    val path = openId.orEmpty()
    val volumeLabels = rememberStorageLabels()
    val unknownStorage = stringResource(R.string.lib_storage_external)
    val unknown = stringResource(R.string.lib_unknown_folder)
    val groups = folderGroups(videos, path, sort, ascending)
    val directVideos = remember(videos, path, unknown) {
        videos.filter { libraryFolderPath(it, unknown) == path }
    }
    val savedFolders = rememberSaveableStateHolder()
    val goUp = { onOpen(parentFolderPath(path).ifEmpty { null }) }
    BackHandler(enabled = path.isNotEmpty(), onBack = goUp)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 960.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (path.isNotEmpty()) {
                    IconButton(onClick = goUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.lib_back), tint = TextPrimary)
                    }
                }
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onOpen(null) }) { Text(stringResource(R.string.lib_storage_root), color = Accent) }
                    val segments = path.split('/').filter { it.isNotEmpty() }
                    segments.forEachIndexed { index, segment ->
                        val name = folderDisplayName(segments.take(index + 1).joinToString("/"), volumeLabels, unknownStorage)
                        Icon(Icons.Filled.ChevronRight, null, tint = TextMuted, modifier = Modifier.size(16.dp))
                        TextButton(onClick = { onOpen(segments.take(index + 1).joinToString("/")) }) {
                            Text(name, color = if (index == segments.lastIndex) TextPrimary else Accent, maxLines = 1)
                        }
                    }
                }
            }
            Text(
                folderDisplayName(path, volumeLabels, unknownStorage).ifEmpty { stringResource(R.string.lib_storage_root) },
                color = TextPrimary, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = Space.l, vertical = Space.s),
            )
            savedFolders.SaveableStateProvider(path) {
                val listState = rememberLazyListState()
                val sortKey = "${sort.name}:$ascending"
                var appliedSort by rememberSaveable { mutableStateOf(sortKey) }
                LaunchedEffect(sortKey) {
                    if (appliedSort != sortKey) listState.scrollToItem(0)
                    appliedSort = sortKey
                }
                if (groups.isEmpty() && directVideos.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.lib_empty_search), color = TextMuted)
                    }
                } else if (groups.isEmpty()) {
                    Box(Modifier.weight(1f)) {
                        VideoCollection(grid, directVideos, bookmarks, imageLoader, showFolder = false) { onPlay(directVideos, it) }
                    }
                } else {
                    LazyColumn(state = listState, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = Space.xs)) {
                        items(groups, key = { "folder:${it.id}" }) { group ->
                            FolderRow(group, bookmarks, imageLoader) { onOpen(group.id) }
                        }
                        items(directVideos, key = { "video:${it.uri}" }) { item ->
                            VideoListRow(item, bookmarks[item.uri.toString()], imageLoader, showFolder = false,
                                onClick = { onPlay(directVideos, directVideos.indexOf(item)) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    group: FolderGroup,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    /** Non-null in the two-pane list: highlights the open folder and drops the drill-in chevron. */
    selected: Boolean? = null,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val size = group.sortInfo.sizeBytes
    val count = pluralStringResource(R.plurals.lib_folder_count, group.items.size, group.items.size)
    val subfolders = remember(group) { group.items.mapNotNull { directChildFolderPath(libraryFolderPath(it, group.name), group.id) }.distinct().size }
    val folderCount = if (subfolders > 0) pluralStringResource(R.plurals.lib_subfolder_count, subfolders, subfolders) else null
    val meta = listOfNotNull(count, folderCount, size.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) }).joinToString(" · ")
    val newCount = group.items.count { isNew(it, bookmarks[it.uri.toString()]) }
    MediaRow(
        title = group.name,
        meta = meta,
        onClick = onClick,
        modifier = if (selected == true) Modifier.background(SurfaceHigh) else Modifier,
        thumbnailWidth = 76.dp,
        thumbnailHeight = 48.dp,
        titleLines = if (selected == null) 1 else 2,
        thumbnail = { FolderMosaic(group.items, imageLoader) },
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
            if (selected == null) Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextMuted)
        },
    )
}

@Composable
private fun FolderTree(
    videos: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    sort: LibrarySort,
    ascending: Boolean,
    onPlay: (queue: List<VideoItem>, index: Int) -> Unit,
) {
    val unknown = stringResource(R.string.lib_unknown_folder)
    val labels = rememberStorageLabels()
    val roots = remember(videos, unknown, labels) { buildFolderTree(videos, unknown, labels) }
    var expandedRaw by rememberSaveable { mutableStateOf("") }
    val expanded = expandedRaw.split('\n').filter { it.isNotEmpty() }.toSet()
    val listState = rememberLazyListState()
    LaunchedEffect(sort, ascending) { listState.scrollToItem(0) }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = Space.xs),
    ) {
        items(flattenTree(roots, expanded, folderComparator(sort, ascending)), key = { it.key }) { row ->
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
) {
    var sortInfo = FolderSortInfo(path, name)
}

private fun buildFolderTree(videos: List<VideoItem>, unknown: String, labels: Map<String, String>): List<TreeFolder> {
    val roots = linkedMapOf<String, TreeFolder>()
    videos.forEach { item ->
        val segments = pathSegments(item, unknown)
        var map = roots
        var path = ""
        var node: TreeFolder? = null
        segments.forEach { segment ->
            path = if (path.isEmpty()) segment else "$path/$segment"
            val folder = map.getOrPut(segment) { TreeFolder(path, folderDisplayName(path, labels, unknown)) }
            folder.sortInfo = folder.sortInfo.including(item.dateAddedEpochSec, item.durationMs, item.sizeBytes)
            node = folder
            map = folder.children
        }
        node?.videos?.add(item)
    }
    return roots.values.toList()
}

private fun pathSegments(item: VideoItem, unknown: String): List<String> {
    return libraryFolderPath(item, unknown).split('/')
}

private fun flattenTree(
    nodes: List<TreeFolder>,
    expanded: Set<String>,
    comparator: Comparator<FolderSortInfo>,
    depth: Int = 0,
): List<TreeRow> {
    val rows = ArrayList<TreeRow>()
    nodes.sortedWith { left, right -> comparator.compare(left.sortInfo, right.sortInfo) }.forEach { node ->
        val count = videoCount(node)
        rows += TreeRow.Folder(node.path, node.name, count, depth)
        if (node.path in expanded) {
            rows += flattenTree(node.children.values.toList(), expanded, comparator, depth + 1)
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

@Composable
private fun rememberStorageLabels(): Map<String, String> {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val primary = stringResource(R.string.lib_storage_primary)
    return remember(context, configuration, primary) {
        val labels = mutableMapOf("external_primary" to primary)
        context.getSystemService(StorageManager::class.java)?.storageVolumes?.forEach { volume ->
            val id = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) volume.mediaStoreVolumeName
                else if (volume.isPrimary) "external_primary" else volume.uuid?.lowercase(Locale.ROOT)
            if (id != null) labels[id] = volume.getDescription(context)
        }
        labels
    }
}

/** The folder's four newest videos in a 2×2 tile, so a folder is recognizable without opening it. */
@Composable
private fun FolderMosaic(items: List<VideoItem>, imageLoader: ImageLoader) {
    val recent = remember(items) { items.sortedByDescending { it.dateAddedEpochSec }.take(4) }
    Column(Modifier.fillMaxSize().background(SurfaceHigh), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        for (row in 0..1) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                for (col in 0..1) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        recent.getOrNull(row * 2 + col)?.let {
                            VideoThumbnail(uri = it.uri, imageLoader = imageLoader, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}
