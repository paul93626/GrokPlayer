package com.grokplayer.ui.library

import android.content.Intent
import androidx.compose.ui.platform.LocalConfiguration
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.os.storage.StorageManager
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grokplayer.data.canScanHiddenFolders
import coil.ImageLoader
import android.net.Uri
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.grokplayer.domain.Bookmark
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
    imageLoader: ImageLoader,
) {
    val repository = LocalVideoRepository.current
    val preferences = LocalUserPreferences.current
    val prefs by preferences.prefs.collectAsState(initial = UserPrefs())
    val context = LocalContext.current
    val access = rememberVideoAccess()
    val application = context.applicationContext
    val model = viewModel { LibraryViewModel(repository::loadVideos) { loadHiddenVideos(application, it) } }
    val library by model.state.collectAsState()
    val videos = library.videos
    val loading = library.loading
    val blocked = library.blocked
    var hiddenAllowed by remember { mutableStateOf(canScanHiddenFolders()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    // Storage/permission changes invalidate cached hidden paths before they can be shown again.
    fun storageStamp() = application.getSystemService(StorageManager::class.java)?.storageVolumes
        ?.joinToString { "${it.uuid}:${it.state}" }.orEmpty()
    var volumes by remember { mutableStateOf(storageStamp()) }
    DisposableEffect(lifecycleOwner, model) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hiddenAllowed = canScanHiddenFolders()
                val next = storageStamp()
                if (volumes != next) { model.invalidate(); volumes = next }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val bookmarks by repository.bookmarks().collectAsState(initial = emptyMap())
    var reload by remember { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sortFieldName by rememberSaveable { mutableStateOf(LibrarySort.Date.name) }
    var ascending by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var tabName by rememberSaveable { mutableStateOf(LibraryTab.Folders.name) }
    val tab = LibraryTab.entries.firstOrNull { it.name == tabName } ?: LibraryTab.Folders
    var grid by rememberSaveable { mutableStateOf(false) }
    var showPaths by rememberSaveable { mutableStateOf(false) }
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var overflow by remember { mutableStateOf(false) }
    var showUrl by remember { mutableStateOf(false) }
    var urlText by remember { mutableStateOf("") }
    var urlError by remember { mutableStateOf(false) }
    val sortField = LibrarySort.entries.firstOrNull { it.name == sortFieldName } ?: LibrarySort.Date
    val focusManager = LocalFocusManager.current
    val loadingLabel = stringResource(R.string.lib_loading)
    val unknownFolder = stringResource(R.string.lib_unknown_folder)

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

    LaunchedEffect(access.granted, reload, prefs.showHidden, hiddenAllowed, volumes) {
        model.load(access.granted, prefs.showHidden, hiddenAllowed)
    }
    LaunchedEffect(videos, loading) {
        if (!loading) openFolderId?.let { path ->
            if (videos.none { isWithinFolder(libraryFolderPath(it, unknownFolder), path) }) openFolderId = null
        }
    }

    val ordered = remember(videos, sortField, ascending, bookmarks) { videos.arranged(sortField, ascending, bookmarks) }
    val continueItems = remember(videos, bookmarks) { videos.continueWatching(bookmarks) }
    val shown = remember(ordered, query, tab, openFolderId, showPaths, unknownFolder) {
        val scoped = if (tab == LibraryTab.Folders && !showPaths && !openFolderId.isNullOrEmpty()) {
            ordered.filter { isWithinFolder(libraryFolderPath(it, unknownFolder), openFolderId.orEmpty()) }
        } else ordered
        if (query.isBlank()) scoped else scoped.filter {
            it.displayName.contains(query, ignoreCase = true) ||
                (tab == LibraryTab.Folders && libraryFolderPath(it, unknownFolder).contains(query, ignoreCase = true))
        }
    }

    val refresh = {
        access.recheck()
        model.invalidate()
        reload++
        Unit
    }
    // Coalesce indexed-media changes; hidden filesystem changes use explicit refresh.
    DisposableEffect(model, context) {
        val handler = Handler(Looper.getMainLooper())
        val refreshMedia = Runnable { model.invalidate(); reload++ }
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacks(refreshMedia)
                handler.postDelayed(refreshMedia, 300)
            }
        }
        context.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        onDispose {
            context.contentResolver.unregisterContentObserver(observer)
            handler.removeCallbacks(refreshMedia)
            model.stopLoading()
        }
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
                        val activeTab = tab
                        // Matches LibraryBrowser: the two-pane layout lists every folder that holds videos.
                        val twoPane = LocalConfiguration.current.screenWidthDp >= 600
                        val folderCount = remember(shown, openFolderId, unknownFolder, twoPane) {
                            if (twoPane) {
                                shown.map { libraryFolderPath(it, unknownFolder) }.distinct().size
                            } else {
                                shown.mapNotNull { directChildFolderPath(libraryFolderPath(it, unknownFolder), openFolderId.orEmpty()) }.distinct().size
                            }
                        }
                        val openCount = shown.count { libraryFolderPath(it, unknownFolder) == openFolderId.orEmpty() }
                        Row(
                            modifier = Modifier
                                .widthIn(max = 960.dp)
                                .fillMaxWidth()
                                .align(Alignment.CenterHorizontally)
                                .heightIn(min = 48.dp)
                                .padding(start = Space.l, end = Space.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = when {
                                    activeTab == LibraryTab.Folders && !showPaths ->
                                        listOfNotNull(
                                            if (folderCount > 0) pluralStringResource(R.plurals.lib_folders_count, folderCount, folderCount) else null,
                                            if (openCount > 0) pluralStringResource(R.plurals.lib_video_count, openCount, openCount) else null,
                                        ).joinToString(" · ").ifEmpty { pluralStringResource(R.plurals.lib_video_count, 0, 0) }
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
                                        imageVector = if (ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                                        contentDescription = stringResource(if (ascending) R.string.lib_sort_asc else R.string.lib_sort_desc),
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
                                    onPick = { next, direction ->
                                        sortFieldName = next.name
                                        ascending = direction
                                        sortMenu = false
                                    },
                                )
                            }
                        }
                        if (shown.isEmpty() && (activeTab == LibraryTab.Videos || showPaths)) {
                            Box(Modifier.fillMaxSize().weight(1f)) {
                                LibraryMessage(
                                    icon = Icons.Filled.Search,
                                    title = stringResource(R.string.lib_empty_search),
                                )
                            }
                        } else {
                            VideoSelectionHost(onChanged = refresh, modifier = Modifier.weight(1f)) {
                                // The row scrolls with the grid; hidden while selecting so taps stay selection taps.
                                val selecting = LocalVideoSelection.current?.active == true
                                LibraryBrowser(
                                    tab = activeTab,
                                    grid = grid,
                                    showPaths = showPaths,
                                    sort = sortField,
                                    ascending = ascending,
                                    videos = shown,
                                    bookmarks = bookmarks,
                                    imageLoader = imageLoader,
                                    openFolderId = openFolderId,
                                    onOpenFolder = { openFolderId = it; query = "" },
                                    onPlay = onPlay,
                                    modifier = Modifier.fillMaxSize(),
                                    header = if (activeTab == LibraryTab.Videos && !searching && query.isBlank() && !selecting && continueItems.isNotEmpty()) {
                                        ({ ContinueWatchingRow(continueItems, bookmarks, imageLoader, onPlay) })
                                    } else {
                                        null
                                    },
                                )
                            }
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

@Composable
private fun ContinueWatchingRow(
    queue: List<VideoItem>,
    bookmarks: Map<String, Bookmark>,
    imageLoader: ImageLoader,
    onPlay: (queue: List<VideoItem>, index: Int) -> Unit,
) {
    // Sits inside the grid/list's own content padding, so no horizontal inset here.
    Column(Modifier.fillMaxWidth().padding(top = Space.s)) {
        Text(
            text = stringResource(R.string.lib_continue_watching),
            color = TextPrimary,
            style = MaterialTheme.typography.titleSmall,
        )
        LazyRow(
            contentPadding = PaddingValues(vertical = Space.s),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            itemsIndexed(queue, key = { _, item -> item.uri.toString() }) { index, item ->
                Box(Modifier.width(160.dp)) {
                    VideoGridItem(
                        item = item,
                        bookmark = bookmarks[item.uri.toString()],
                        imageLoader = imageLoader,
                        showFolder = true,
                        onClick = { onPlay(queue, index) },
                    )
                }
            }
        }
    }
}

private fun sortLabelId(sort: LibrarySort): Int = when (sort) {
    LibrarySort.Date -> R.string.lib_sort_date
    LibrarySort.Name -> R.string.lib_sort_name
    LibrarySort.Duration -> R.string.lib_sort_duration
    LibrarySort.Size -> R.string.lib_sort_size
    LibrarySort.Recent -> R.string.lib_sort_recent
}

@Composable
private fun SortMenu(
    expanded: Boolean,
    current: LibrarySort,
    ascending: Boolean,
    onDismiss: () -> Unit,
    onPick: (LibrarySort, Boolean) -> Unit,
) {
    if (!expanded) return
    var selectedField by remember { mutableStateOf(current) }
    var selectedAscending by remember { mutableStateOf(ascending) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceHigh,
        title = { Text(stringResource(R.string.lib_sort)) },
        confirmButton = { TextButton(onClick = { onPick(selectedField, selectedAscending) }) { Text(stringResource(R.string.lib_apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.lib_cancel)) } },
        text = { Column {
        SortRow(
            label = stringResource(R.string.lib_sort_date),
            selected = selectedField == LibrarySort.Date,
            ascending = selectedAscending,
            onClick = { selectedField = LibrarySort.Date },
        )
        SortRow(
            label = stringResource(R.string.lib_sort_name),
            selected = selectedField == LibrarySort.Name,
            ascending = selectedAscending,
            onClick = { selectedField = LibrarySort.Name },
        )
        SortRow(
            label = stringResource(R.string.lib_sort_duration),
            selected = selectedField == LibrarySort.Duration,
            ascending = selectedAscending,
            onClick = { selectedField = LibrarySort.Duration },
        )
        SortRow(
            label = stringResource(R.string.lib_sort_size),
            selected = selectedField == LibrarySort.Size,
            ascending = selectedAscending,
            onClick = { selectedField = LibrarySort.Size },
        )
        SortRow(
            label = stringResource(R.string.lib_sort_recent),
            selected = selectedField == LibrarySort.Recent,
            ascending = selectedAscending,
            onClick = { selectedField = LibrarySort.Recent },
        )
        HorizontalDivider()
        SortRow(stringResource(R.string.lib_sort_asc), selectedAscending, true) { selectedAscending = true }
        SortRow(stringResource(R.string.lib_sort_desc), !selectedAscending, false) { selectedAscending = false }
        } },
    )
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
