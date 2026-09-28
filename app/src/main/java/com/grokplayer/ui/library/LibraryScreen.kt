package com.grokplayer.ui.library

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import com.grokplayer.ui.theme.Hairline
import com.grokplayer.ui.theme.Space
import androidx.core.net.toUri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokplayer.R
import com.grokplayer.data.loadHiddenVideos
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.grokplayer.domain.UserPrefs
import com.grokplayer.domain.VideoItem
import com.grokplayer.ui.LocalUserPreferences
import com.grokplayer.ui.LocalVideoRepository
import com.grokplayer.ui.theme.Accent
import com.grokplayer.ui.theme.Danger
import com.grokplayer.ui.theme.Ink
import com.grokplayer.ui.theme.SurfaceHigh
import com.grokplayer.ui.theme.SurfaceInk
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary
import java.util.Locale

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onPlay: (queue: List<VideoItem>, index: Int) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val repository = LocalVideoRepository.current
    val preferences = LocalUserPreferences.current
    val prefs by preferences.prefs.collectAsState(initial = UserPrefs())
    val context = LocalContext.current
    val access = rememberVideoAccess()
    val imageLoader = rememberVideoImageLoader()
    val bookmarks by repository.bookmarks().collectAsState(initial = emptyMap())
    var videos by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var loading by remember { mutableStateOf(access.granted) }
    var blocked by remember { mutableStateOf(!access.granted) }
    var reload by remember { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sortFieldName by rememberSaveable { mutableStateOf(LibrarySort.Date.name) }
    var ascending by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var tabName by rememberSaveable { mutableStateOf(LibraryTab.Folders.name) }
    val tab = LibraryTab.entries.firstOrNull { it.name == tabName } ?: LibraryTab.Folders
    var grid by rememberSaveable { mutableStateOf(true) }
    var showPaths by rememberSaveable { mutableStateOf(false) }
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var overflow by remember { mutableStateOf(false) }
    var showUrl by remember { mutableStateOf(false) }
    var urlText by remember { mutableStateOf("") }
    var urlError by remember { mutableStateOf(false) }
    val sortField = LibrarySort.entries.firstOrNull { it.name == sortFieldName } ?: LibrarySort.Date
    val focusManager = LocalFocusManager.current
    val loadingLabel = stringResource(R.string.lib_loading)

    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // Provider declined a persistable grant; the temporary grant can still play.
        }
        val segment = uri.lastPathSegment?.let(Uri::decode)?.takeIf { it.isNotBlank() }
        onPlay(
            listOf(
                singleVideo(
                    uri = uri,
                    displayName = segment ?: context.getString(R.string.lib_opened_file),
                    bucketId = "opened",
                    bucketName = context.getString(R.string.lib_bucket_opened),
                ),
            ),
            0,
        )
    }

    LaunchedEffect(access.granted, reload, prefs.showHidden) {
        if (!access.granted) {
            blocked = true
            loading = false
            return@LaunchedEffect
        }
        loading = true
        blocked = false
        try {
            val indexed = repository.loadVideos()
            videos = indexed
            if (prefs.showHidden) {
                val hidden = try {
                    loadHiddenVideos(context, indexed)
                } catch (_: SecurityException) {
                    emptyList() // All files access was revoked; show the indexed library only.
                }
                videos = indexed + hidden
            }
            blocked = false
        } catch (_: SecurityException) {
            videos = emptyList()
            blocked = true
        }
        // A folder that vanished (deleted, permission changed) must not stay "open" invisibly.
        openFolderId?.let { id -> if (videos.none { it.bucketId.ifBlank { "unknown" } == id }) openFolderId = null }
        loading = false
    }

    val shown = remember(videos, query, sortField, ascending) {
        videos.matchingQuery(query).arranged(sortField, ascending)
    }
    val refresh = {
        access.recheck()
        reload++
        Unit
    }
    val scope = rememberCoroutineScope()
    val toggleHidden = rememberShowHiddenToggle(prefs.showHidden) { on ->
        scope.launch { preferences.update { it.copy(showHidden = on) } }
    }

    Box(Modifier.fillMaxSize()) {
        LibraryScaffold(
            title = {
                if (searching) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.lib_search_hint),
                                color = TextMuted,
                            )
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { focusManager.clearFocus() },
                        ),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                            cursorColor = Accent,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedPlaceholderColor = TextMuted,
                            unfocusedPlaceholderColor = TextMuted,
                        ),
                    )
                } else {
                    GrokBrand()
                }
            },
            actions = {
                IconButton(
                    onClick = {
                        if (searching) {
                            searching = false
                            query = ""
                            focusManager.clearFocus()
                        } else {
                            searching = true
                        }
                    },
                ) {
                    Icon(
                        imageVector = if (searching) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = stringResource(
                            if (searching) R.string.lib_close_search else R.string.lib_search,
                        ),
                    )
                }
                IconButton(onClick = { grid = !grid }) {
                    Icon(
                        imageVector = if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                        contentDescription = stringResource(if (grid) R.string.lib_view_as_list else R.string.lib_view_as_grid),
                    )
                }
                Box {
                    IconButton(onClick = { overflow = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.lib_more))
                    }
                    DropdownMenu(
                        expanded = overflow,
                        onDismissRequest = { overflow = false },
                        containerColor = SurfaceHigh,
                    ) {
                        OverflowItem(stringResource(R.string.lib_open_file), Icons.Filled.FileOpen) {
                            overflow = false
                            openDocument.launch(arrayOf("video/*"))
                        }
                        OverflowItem(stringResource(R.string.lib_open_url), Icons.Filled.Link) {
                            overflow = false
                            urlText = ""
                            urlError = false
                            showUrl = true
                        }
                        OverflowItem(
                            label = stringResource(R.string.lib_show_paths),
                            icon = Icons.Filled.AccountTree,
                            checked = showPaths,
                        ) {
                            overflow = false
                            showPaths = !showPaths
                            tabName = LibraryTab.Folders.name
                        }
                        OverflowItem(
                            label = stringResource(R.string.lib_show_hidden),
                            icon = Icons.Filled.VisibilityOff,
                            checked = prefs.showHidden,
                        ) {
                            overflow = false
                            toggleHidden()
                        }
                        OverflowItem(stringResource(R.string.lib_refresh), Icons.Filled.Refresh) {
                            overflow = false
                            refresh()
                        }
                        OverflowItem(stringResource(R.string.lib_settings), Icons.Filled.Settings) {
                            overflow = false
                            onOpenSettings()
                        }
                    }
                }
            },
            extraBar = {
                if (!searching || query.isBlank()) {
                    PrimaryTabRow(
                        selectedTabIndex = tab.ordinal,
                        containerColor = Color.Transparent,
                        contentColor = TextPrimary,
                        indicator = {
                            TabRowDefaults.PrimaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tab.ordinal, matchContentSize = true),
                                color = Accent,
                            )
                        },
                        divider = { HorizontalDivider(color = Hairline) },
                    ) {
                        LibraryTab.entries.forEach { entry ->
                            Tab(
                                selected = entry == tab,
                                onClick = { tabName = entry.name },
                                selectedContentColor = TextPrimary,
                                unselectedContentColor = TextMuted,
                                text = {
                                    Text(
                                        text = stringResource(
                                            if (entry == LibraryTab.Folders) R.string.lib_tab_folders else R.string.lib_tab_videos,
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding),
            ) {
                when {
                    blocked -> PermissionPanel(
                        onGrant = {
                            if (access.granted) reload++ else access.request()
                            Unit
                        },
                        onOpenFile = { openDocument.launch(arrayOf("video/*")) },
                    )
                    loading && videos.isEmpty() -> LibraryLoading(loadingLabel)
                    videos.isEmpty() -> LibraryMessage(
                        icon = Icons.Filled.Movie,
                        title = stringResource(R.string.lib_empty_title),
                        body = stringResource(R.string.lib_empty_body),
                        actionLabel = stringResource(R.string.lib_open_file),
                        onAction = { openDocument.launch(arrayOf("video/*")) },
                    )
                    else -> Column(Modifier.fillMaxSize()) {
                        val searchingNow = searching && query.isNotBlank()
                        val activeTab = if (searchingNow) LibraryTab.Videos else tab
                        val folderCount = remember(shown) { shown.map { it.bucketId.ifBlank { "unknown" } }.distinct().size }
                        val openCount = openFolderId
                            ?.let { id -> shown.count { it.bucketId.ifBlank { "unknown" } == id } }
                            ?.takeIf { it > 0 }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(start = Space.l, end = Space.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = when {
                                    activeTab == LibraryTab.Folders && !showPaths && openCount != null ->
                                        pluralStringResource(R.plurals.lib_video_count, openCount, openCount)
                                    activeTab == LibraryTab.Folders && !showPaths ->
                                        pluralStringResource(R.plurals.lib_folders_count, folderCount, folderCount)
                                    else -> pluralStringResource(R.plurals.lib_video_count, shown.size, shown.size)
                                },
                                color = TextMuted,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Box {
                                TextButton(onClick = { sortMenu = true }) {
                                    Text(
                                        text = stringResource(sortLabelId(sortField)),
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Sort,
                                        contentDescription = stringResource(R.string.lib_sort),
                                        tint = TextPrimary,
                                        modifier = Modifier
                                            .padding(start = Space.xs)
                                            .size(20.dp),
                                    )
                                }
                                SortMenu(
                                    expanded = sortMenu,
                                    current = sortField,
                                    ascending = ascending,
                                    onDismiss = { sortMenu = false },
                                    onPick = { next ->
                                        if (sortField == next) {
                                            ascending = !ascending
                                        } else {
                                            sortFieldName = next.name
                                            ascending = initialAscending(next)
                                        }
                                        sortMenu = false
                                    },
                                )
                            }
                        }
                        if (shown.isEmpty()) {
                            Box(Modifier.fillMaxSize().weight(1f)) {
                                LibraryMessage(
                                    icon = Icons.Filled.Search,
                                    title = stringResource(R.string.lib_empty_search),
                                )
                            }
                        } else {
                            LibraryBrowser(
                                tab = activeTab,
                                grid = grid,
                                showPaths = showPaths,
                                videos = shown,
                                bookmarks = bookmarks,
                                imageLoader = imageLoader,
                                openFolderId = openFolderId,
                                onOpenFolder = { openFolderId = it },
                                onPlay = onPlay,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                if (loading && videos.isNotEmpty() && !blocked) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp),
                        color = Accent,
                    )
                }
            }
        }
        if (showUrl) {
            NetworkAddressDialog(
                value = urlText,
                error = urlError,
                onValueChange = {
                    urlText = it
                    urlError = false
                },
                onDismiss = {
                    showUrl = false
                    urlError = false
                },
                onSubmit = {
                    val trimmed = urlText.trim()
                    val uri = parseNetworkUri(trimmed)
                    if (uri == null) {
                        urlError = true
                    } else {
                        val segment = uri.lastPathSegment
                            ?.let(Uri::decode)
                            ?.takeIf { it.isNotBlank() }
                        showUrl = false
                        urlError = false
                        onPlay(
                            listOf(
                                singleVideo(
                                    uri = uri,
                                    displayName = segment ?: trimmed,
                                    bucketId = "network",
                                    bucketName = context.getString(R.string.lib_bucket_network),
                                ),
                            ),
                            0,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun OverflowItem(
    label: String,
    icon: ImageVector,
    checked: Boolean? = null,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = label, color = TextPrimary) },
        onClick = onClick,
        leadingIcon = { Icon(icon, contentDescription = null, tint = TextMuted) },
        trailingIcon = if (checked == true) {
            { Icon(Icons.Filled.Check, contentDescription = null, tint = Accent) }
        } else {
            null
        },
    )
}

private fun sortLabelId(sort: LibrarySort): Int = when (sort) {
    LibrarySort.Date -> R.string.lib_sort_date
    LibrarySort.Name -> R.string.lib_sort_name
    LibrarySort.Duration -> R.string.lib_sort_duration
    LibrarySort.Size -> R.string.lib_sort_size
}

@Composable
private fun SortMenu(
    expanded: Boolean,
    current: LibrarySort,
    ascending: Boolean,
    onDismiss: () -> Unit,
    onPick: (LibrarySort) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = SurfaceHigh,
    ) {
        SortRow(
            label = stringResource(R.string.lib_sort_date),
            selected = current == LibrarySort.Date,
            ascending = ascending,
            onClick = { onPick(LibrarySort.Date) },
        )
        SortRow(
            label = stringResource(R.string.lib_sort_name),
            selected = current == LibrarySort.Name,
            ascending = ascending,
            onClick = { onPick(LibrarySort.Name) },
        )
        SortRow(
            label = stringResource(R.string.lib_sort_duration),
            selected = current == LibrarySort.Duration,
            ascending = ascending,
            onClick = { onPick(LibrarySort.Duration) },
        )
        SortRow(
            label = stringResource(R.string.lib_sort_size),
            selected = current == LibrarySort.Size,
            ascending = ascending,
            onClick = { onPick(LibrarySort.Size) },
        )
    }
}

@Composable
private fun SortRow(
    label: String,
    selected: Boolean,
    ascending: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                color = if (selected) Accent else TextPrimary,
            )
        },
        onClick = onClick,
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Accent,
                )
            }
        } else {
            null
        },
        trailingIcon = if (selected) {
            {
                Icon(
                    imageVector = if (ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                    contentDescription = stringResource(
                        if (ascending) R.string.lib_sort_asc else R.string.lib_sort_desc,
                    ),
                    tint = Accent,
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun NetworkAddressDialog(
    value: String,
    error: Boolean,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceInk,
        title = { Text(text = stringResource(R.string.lib_url_title), color = TextPrimary) },
        text = {
            // Inside the dialog's own window, so the field exists when focus is requested.
            LaunchedEffect(Unit) {
                runCatching { focusRequester.requestFocus() }
            }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                singleLine = true,
                isError = error,
                placeholder = { Text(stringResource(R.string.lib_url_hint)) },
                supportingText = if (error) {
                    { Text(text = stringResource(R.string.lib_url_error), color = Danger) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = Accent,
                    focusedBorderColor = Accent,
                    unfocusedBorderColor = TextMuted,
                    errorBorderColor = Danger,
                    focusedPlaceholderColor = TextMuted,
                    unfocusedPlaceholderColor = TextMuted,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onSubmit) { Text(text = stringResource(R.string.lib_url_play), color = Accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.lib_cancel), color = TextMuted) }
        },
    )
}

private fun singleVideo(
    uri: Uri,
    displayName: String,
    bucketId: String,
    bucketName: String,
): VideoItem {
    return VideoItem(
        id = uri.hashCode().toLong(),
        uri = uri,
        displayName = displayName,
        durationMs = 0L,
        width = 0,
        height = 0,
        sizeBytes = 0L,
        dateAddedEpochSec = 0L,
        bucketId = bucketId,
        bucketDisplayName = bucketName,
        mimeType = "video/*",
    )
}

private val networkSchemes = setOf("http", "https", "rtsp", "rtsps")

private fun parseNetworkUri(raw: String): Uri? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val uri = trimmed.toUri()
    val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
    if (scheme !in networkSchemes) return null
    return uri
}
