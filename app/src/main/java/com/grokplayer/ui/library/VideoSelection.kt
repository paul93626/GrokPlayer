package com.grokplayer.ui.library

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.format.DateFormat
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.grokplayer.R
import com.grokplayer.domain.VideoItem
import com.grokplayer.ui.theme.Accent
import com.grokplayer.ui.theme.Danger
import com.grokplayer.ui.theme.Hairline
import com.grokplayer.ui.theme.OnAccent
import com.grokplayer.ui.theme.OnVideo
import com.grokplayer.ui.theme.Space
import com.grokplayer.ui.theme.SurfaceHigh
import com.grokplayer.ui.theme.SurfaceInk
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary
import java.io.File

/** Multi-select state shared by every video row/tile under [VideoSelectionHost]. */
internal class VideoSelection {
    val selected = mutableStateMapOf<Uri, VideoItem>()
    val active: Boolean get() = selected.isNotEmpty()
    fun toggle(item: VideoItem) {
        if (selected.remove(item.uri) == null) selected[item.uri] = item
    }
}

/** Null outside [VideoSelectionHost], so cards stay plain tap-to-play elsewhere. */
internal val LocalVideoSelection = staticCompositionLocalOf<VideoSelection?> { null }

/** Check circle drawn over a thumbnail while selecting. */
@Composable
internal fun BoxScope.SelectionMark(item: VideoItem) {
    val selection = LocalVideoSelection.current ?: return
    if (!selection.active) return
    val on = item.uri in selection.selected
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(Space.xs)
            .size(22.dp)
            .clip(CircleShape)
            .background(if (on) Accent else OnVideo.badge)
            .border(2.dp, if (on) Accent else OnVideo.contentMuted, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Icon(Icons.Filled.Check, contentDescription = null, tint = OnAccent, modifier = Modifier.size(16.dp))
    }
}

/**
 * Long-press any video to start selecting; the bottom bar then shares, renames,
 * shows info or deletes. MediaStore deletes on Android 11+ use the system request
 * (that dialog is the confirmation); hidden `file://` items get an in-app one.
 */
@Composable
internal fun VideoSelectionHost(onChanged: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val selection = remember { VideoSelection() }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<VideoItem?>(null) }
    var info by remember { mutableStateOf<VideoItem?>(null) }
    var pendingRename by remember { mutableStateOf<Pair<VideoItem, String>?>(null) }
    val failed = stringResource(R.string.lib_action_failed)
    val fail = { Toast.makeText(context, failed, Toast.LENGTH_SHORT).show() }
    val done = { selection.selected.clear(); onChanged() }

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) done()
    }
    val renameLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        val request = pendingRename
        pendingRename = null
        if (it.resultCode == Activity.RESULT_OK && request != null) {
            if (updateDisplayName(context, request.first, request.second)) done() else fail()
        }
    }

    fun deleteSelected() {
        val (media, files) = selection.selected.values.partition { it.uri.scheme == "content" }
        files.forEach { item ->
            if (item.uri.path?.let { File(it).delete() } == true) selection.selected.remove(item.uri) else fail()
        }
        if (files.isNotEmpty()) onChanged()
        if (media.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val request = MediaStore.createDeleteRequest(context.contentResolver, media.map { it.uri })
            deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            return
        }
        // note: Android 8-10 deletes one by one and stops at the first item needing a grant.
        for (item in media) {
            try {
                if (context.contentResolver.delete(item.uri, null, null) > 0) selection.selected.remove(item.uri) else fail()
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                    deleteLauncher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
                } else {
                    fail()
                }
                break
            }
        }
        onChanged()
    }

    fun rename(item: VideoItem, name: String) {
        if (item.uri.scheme == "file") {
            val file = item.uri.path?.let(::File)
            if (file != null && file.renameTo(File(file.parentFile, name))) done() else fail()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pendingRename = item to name
            val request = MediaStore.createWriteRequest(context.contentResolver, listOf(item.uri))
            renameLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            return
        }
        try {
            if (updateDisplayName(context, item, name)) done() else fail()
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                pendingRename = item to name
                renameLauncher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } else {
                fail()
            }
        }
    }

    fun share() {
        // Hidden-folder files have no content URI to grant, so only indexed videos are shared.
        val uris = selection.selected.keys.filter { it.scheme == "content" }
        if (uris.isEmpty()) return fail()
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        send.type = "video/*"
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
    }

    BackHandler(enabled = selection.active) { selection.selected.clear() }

    CompositionLocalProvider(LocalVideoSelection provides selection) {
        Column(modifier) {
            if (selection.active) {
                val bytes = selection.selected.values.sumOf { it.sizeBytes }
                Row(
                    modifier = Modifier.fillMaxWidth().background(SurfaceHigh).padding(end = Space.l),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { selection.selected.clear() }) {
                        Icon(Icons.Filled.Close, stringResource(R.string.lib_clear_selection), tint = TextPrimary)
                    }
                    Text(
                        stringResource(R.string.lib_selected_count, selection.selected.size, Formatter.formatShortFileSize(context, bytes)),
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Box(Modifier.weight(1f)) { content() }
            if (selection.active) {
                val single = selection.selected.values.singleOrNull()
                HorizontalDivider(color = Hairline)
                Row(
                    modifier = Modifier.fillMaxWidth().background(SurfaceInk).padding(vertical = Space.xs),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    SelectionAction(Icons.Filled.Share, stringResource(R.string.lib_share), TextPrimary, true) { share() }
                    SelectionAction(Icons.Filled.Edit, stringResource(R.string.lib_rename), TextPrimary, single != null) { renaming = single }
                    SelectionAction(Icons.Filled.Info, stringResource(R.string.lib_info), TextPrimary, single != null) { info = single }
                    SelectionAction(Icons.Filled.Delete, stringResource(R.string.lib_delete), Danger, true) {
                        val systemConfirms = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                            selection.selected.keys.all { it.scheme == "content" }
                        if (systemConfirms) deleteSelected() else confirmDelete = true
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        val bytes = selection.selected.values.sumOf { it.sizeBytes }
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.lib_delete_many_title, selection.selected.size)) },
            text = { Text(stringResource(R.string.lib_delete_body, Formatter.formatShortFileSize(context, bytes))) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; deleteSelected() }) {
                    Text(stringResource(R.string.lib_delete), color = Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.lib_cancel), color = TextMuted) }
            },
        )
    }

    renaming?.let { item ->
        var name by remember(item) { mutableStateOf(item.displayName) }
        val valid = name.isNotBlank() && '/' !in name && name != item.displayName
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.lib_rename)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.lib_rename_hint)) },
                )
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = { renaming = null; rename(item, name.trim()) }) {
                    Text(stringResource(R.string.lib_apply), color = if (valid) Accent else TextMuted)
                }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.lib_cancel), color = TextMuted) }
            },
        )
    }

    info?.let { item ->
        val rows = listOfNotNull(
            R.string.lib_info_path to (item.relativePath.ifBlank { null } ?: item.uri.path.orEmpty()),
            (R.string.lib_info_resolution to "${item.width}×${item.height}").takeIf { item.width > 0 && item.height > 0 },
            (R.string.lib_info_duration to formatDuration(item.durationMs)).takeIf { item.durationMs > 0 },
            R.string.lib_info_size to Formatter.formatShortFileSize(context, item.sizeBytes),
            (R.string.lib_info_date to DateFormat.getDateFormat(context).format(item.dateAddedEpochSec * 1000L))
                .takeIf { item.dateAddedEpochSec > 0 },
            (R.string.lib_info_type to item.mimeType).takeIf { item.mimeType.isNotBlank() },
        )
        AlertDialog(
            onDismissRequest = { info = null },
            title = { Text(videoTitle(item)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    rows.forEach { (label, value) ->
                        Column {
                            Text(stringResource(label), color = TextMuted, style = MaterialTheme.typography.labelMedium)
                            Text(value, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { info = null }) { Text(stringResource(R.string.lib_close), color = Accent) } },
        )
    }
}

@Composable
private fun SelectionAction(icon: ImageVector, label: String, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    val color = if (enabled) tint else TextMuted.copy(alpha = 0.5f)
    TextButton(onClick = onClick, enabled = enabled) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = color)
            Text(label, color = color, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun updateDisplayName(context: Context, item: VideoItem, name: String): Boolean {
    val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }
    return context.contentResolver.update(item.uri, values, null, null) > 0
}
