package com.grokplayer

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.map
import com.grokplayer.data.createUserPreferences
import com.grokplayer.data.createVideoRepository
import com.grokplayer.player.ActivePlayback
import com.grokplayer.player.PlaybackService
import com.grokplayer.ui.LocalQueue
import com.grokplayer.ui.LocalUserPreferences
import com.grokplayer.ui.LocalVideoRepository
import com.grokplayer.ui.QueueViewModel
import com.grokplayer.ui.nav.AppNav
import com.grokplayer.ui.shell.ShellBridge
import com.grokplayer.ui.theme.GrokPlayerTheme
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val queueViewModel: QueueViewModel by viewModels()
    private val preferences by lazy { createUserPreferences(this) }
    private val repository by lazy { createVideoRepository(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleViewIntent(intent)
        setContent {
            val dynamicColor by remember { preferences.prefs.map { it.dynamicColor } }
                .collectAsState(initial = false)
            GrokPlayerTheme(dynamicColor = dynamicColor) {
                CompositionLocalProvider(
                    LocalUserPreferences provides preferences,
                    LocalVideoRepository provides repository,
                    LocalQueue provides queueViewModel,
                ) {
                    AppNav()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // API 31+ enters automatically through setAutoEnterEnabled (see updatePipParams).
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) maybeEnterPip()
    }

    override fun onStart() {
        super.onStart()
        ShellBridge.onChanged = { updatePipParams() }
        updatePipParams()
    }

    override fun onDestroy() {
        if (isFinishing) ShellBridge.onChanged = null
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        // X on the PiP window: onStop already ran while PiP was still true, so the player's
        // ON_STOP skipped its pause. CREATED (not STARTED) means dismissed, not expanded.
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) {
            ActivePlayback.backgroundWanted = false
            ActivePlayback.controls?.pause()
            if (ActivePlayback.serviceRunning) stopService(Intent(this, PlaybackService::class.java))
        }
    }

    private fun handleViewIntent(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> sharedStream(intent)
            else -> null
        } ?: return
        queueViewModel.pendingUri = uri
        queueViewModel.pendingTitle = displayNameOf(uri) ?: uri.lastPathSegment ?: "Video"
        queueViewModel.items = emptyList()
        queueViewModel.startIndex = 0
    }

    /** Share sheet: the video arrives as EXTRA_STREAM (with a read grant on the ClipData). */
    private fun sharedStream(intent: Intent): android.net.Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri

    /** content:// URIs end in an opaque id (e.g. ".../media/83016"); ask the provider for the file name. */
    private fun displayNameOf(uri: android.net.Uri): String? {
        if (uri.scheme != "content") return null
        return runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0)?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } else null
                }
        }.getOrNull()
    }

    private fun pipSupported(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** Keeps the system's PiP params current so API 31+ can auto-enter with a smooth transition. */
    private fun updatePipParams() {
        if (!pipSupported() || isFinishing || isDestroyed) return
        val eligible = ShellBridge.allowPip && ShellBridge.playing && ShellBridge.activePlayer != null
        runCatching { setPictureInPictureParams(buildPipParams(autoEnter = eligible)) }
    }

    private fun maybeEnterPip() {
        if (ShellBridge.activePlayer == null) return
        if (!ShellBridge.allowPip || !ShellBridge.playing) return
        if (!pipSupported()) return
        runCatching { enterPictureInPictureMode(buildPipParams(autoEnter = true)) }
    }

    /** Explicit PiP request from the player (More → PiP); ignores the auto-PiP preference. */
    fun enterPipNow(): Boolean {
        if (ShellBridge.activePlayer == null || !pipSupported()) return false
        return runCatching { enterPictureInPictureMode(buildPipParams(autoEnter = ShellBridge.playing)) }
            .getOrDefault(false)
    }

    val canEnterPip: Boolean get() = pipSupported()

    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams {
        val size = ShellBridge.activePlayer?.videoSize
        val width = size?.width ?: 16
        val height = size?.height ?: 9
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(pipRational(width, height))
        videoRectHint(width, height)?.let { builder.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    /** Where the fitted video sits in the window, so the PiP animation starts from the picture. */
    private fun videoRectHint(width: Int, height: Int): Rect? {
        val decor = window?.decorView ?: return null
        val boundsW = decor.width
        val boundsH = decor.height
        if (boundsW <= 0 || boundsH <= 0 || width <= 0 || height <= 0) return null
        val videoRatio = width.toFloat() / height.toFloat()
        val boundsRatio = boundsW.toFloat() / boundsH.toFloat()
        return if (videoRatio > boundsRatio) {
            val fittedH = (boundsW / videoRatio).roundToInt()
            val top = (boundsH - fittedH) / 2
            Rect(0, top, boundsW, top + fittedH)
        } else {
            val fittedW = (boundsH * videoRatio).roundToInt()
            val left = (boundsW - fittedW) / 2
            Rect(left, 0, left + fittedW, boundsH)
        }
    }

    private fun pipRational(width: Int, height: Int): Rational {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val ratio = (w.toFloat() / h.toFloat()).coerceIn(0.42f, 2.39f)
        val rw = 1000
        val rh = (1000f / ratio).roundToInt().coerceAtLeast(1)
        return Rational(rw, rh)
    }
}
