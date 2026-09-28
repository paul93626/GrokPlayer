package com.grokplayer.ui.library

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.grokplayer.R
import com.grokplayer.data.canScanHiddenFolders
import com.grokplayer.ui.theme.Accent
import com.grokplayer.ui.theme.Ink
import com.grokplayer.ui.theme.SurfaceInk
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary

internal class VideoAccess(
    val granted: Boolean,
    val request: () -> Unit,
    val recheck: () -> Unit,
)

internal fun Context.hasVideoReadAccess(): Boolean {
    if (isGranted(videoReadPermission())) return true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    ) {
        return true
    }
    return false
}

@Composable
internal fun rememberVideoAccess(): VideoAccess {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.hasVideoReadAccess()) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = context.hasVideoReadAccess()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = context.hasVideoReadAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val request = {
        val permission = videoReadPermission()
        val activity = context.findActivity()
        val rationale = activity?.shouldShowRequestPermissionRationale(permission) == true
        if (asked && !rationale) {
            openAppSettings(context)
        } else {
            asked = true
            launcher.launch(permission)
        }
    }
    val recheck = { granted = context.hasVideoReadAccess() }
    return VideoAccess(
        granted = granted,
        request = request,
        recheck = recheck,
    )
}

@Composable
internal fun PermissionPanel(
    onGrant: () -> Unit,
    onOpenFile: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.VideoLibrary,
            contentDescription = null,
            tint = Accent,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.lib_permission_title),
            color = TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.lib_permission_body),
            color = TextMuted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onGrant,
            colors = ButtonDefaults.buttonColors(
                containerColor = Accent,
                contentColor = Ink,
            ),
        ) {
            Text(stringResource(R.string.lib_permission_grant))
        }
        if (onOpenFile != null) {
            TextButton(onClick = onOpenFile) {
                Text(stringResource(R.string.lib_open_file))
            }
        }
    }
}

/**
 * On/off switch for hidden folders, shared by the library menu and Settings.
 * Turning it on first sends the user to the system "All files access" page (Android 11+);
 * the preference flips only once that access is actually granted.
 */
@Composable
internal fun rememberShowHiddenToggle(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(canScanHiddenFolders()) }
    var asking by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = canScanHiddenFolders()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(granted, pending) {
        if (pending && granted) {
            pending = false
            onChange(true)
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            containerColor = SurfaceInk,
            title = { Text(stringResource(R.string.lib_hidden_access_title), color = TextPrimary) },
            text = { Text(stringResource(R.string.lib_hidden_access_body), color = TextMuted) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        pending = true
                        openAllFilesAccess(context)
                    },
                ) { Text(stringResource(R.string.lib_hidden_access_open), color = Accent) }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) {
                    Text(stringResource(R.string.lib_cancel), color = TextMuted)
                }
            },
        )
    }
    return {
        when {
            enabled -> onChange(false)
            granted -> onChange(true)
            else -> asking = true
        }
    }
}

private fun openAllFilesAccess(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val appPage = Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(appPage)
    } catch (_: ActivityNotFoundException) {
        // Some OEM builds only ship the list page.
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun videoReadPermission(): String {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
}

private fun Context.isGranted(permission: String): Boolean {
    return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
