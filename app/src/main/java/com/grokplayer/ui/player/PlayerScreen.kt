package com.grokplayer.ui.player

import com.grokplayer.ui.components.resolutionLabel
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.focus.onFocusChanged
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.grokplayer.R
import com.grokplayer.domain.DecoderPreference
import com.grokplayer.domain.InterpolationMode
import com.grokplayer.domain.OrientationLock
import com.grokplayer.domain.UserPrefs
import com.grokplayer.player.ActivePlayback
import com.grokplayer.player.PlaybackService
import com.grokplayer.player.PlayerEngine
import com.grokplayer.ui.LocalQueue
import com.grokplayer.ui.LocalUserPreferences
import com.grokplayer.ui.theme.Accent
import com.grokplayer.ui.theme.AccentWarm
import com.grokplayer.ui.theme.SurfaceHigh
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary
import kotlin.math.abs
import kotlin.math.roundToInt
import com.grokplayer.domain.AspectMode
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import com.grokplayer.player.AspectLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.grokplayer.ui.components.displayTitle
import com.grokplayer.ui.theme.GrokShapes
import com.grokplayer.ui.theme.Motion
import com.grokplayer.ui.theme.OnVideo
import com.grokplayer.ui.theme.Space

internal enum class PlayerSheet {
    None,
    Speed,
    Aspect,
    Interpolation,
    Tracks,
    More,
    Equalizer,
    Sleep,
    Ab,
    SubtitleStyle,
    Queue,
}

internal val Speeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)

/** Panels reached from the More grid; they show a back arrow to it. */
internal val MoreChildren = setOf(PlayerSheet.Equalizer, PlayerSheet.Sleep, PlayerSheet.Ab, PlayerSheet.Queue)

/** The panel a sub-panel returns to on back; null for top-level sheets. */
internal fun parentSheet(sheet: PlayerSheet): PlayerSheet? = when (sheet) {
    in MoreChildren -> PlayerSheet.More
    PlayerSheet.SubtitleStyle -> PlayerSheet.Tracks
    else -> null
}

internal fun orientationToast(context: Context, lock: OrientationLock): String = context.getString(
    when (lock) {
        OrientationLock.LANDSCAPE -> R.string.player_rotate_locked_landscape
        OrientationLock.PORTRAIT -> R.string.player_rotate_locked_portrait
        OrientationLock.SENSOR, OrientationLock.VIDEO -> R.string.player_orientation_auto
    },
)

/** Screen orientation to request for [lock]; VIDEO follows the picture's shape once its size is known. */
internal fun resolveOrientation(lock: OrientationLock, videoWidth: Int, videoHeight: Int): Int = when (lock) {
    OrientationLock.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    OrientationLock.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    OrientationLock.SENSOR -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
    OrientationLock.VIDEO -> when {
        videoWidth <= 0 || videoHeight <= 0 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
        videoWidth >= videoHeight -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }
}
internal val SleepChoices = intArrayOf(15, 30, 45, 60)

/** After a double-tap seek, single taps on the same side keep seeking for this long. */
internal const val SEEK_STREAK_MS = 700L

@Composable
fun PlayerScreen(onBack: () -> Unit) {
    val viewModel = viewModel<PlayerViewModel>()
    val engine = viewModel.engine
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val queue = LocalQueue.current
    val preferences = LocalUserPreferences.current
    val scope = rememberCoroutineScope()
    val state by engine.state.collectAsStateWithLifecycle()
    val stats by engine.host.stats.collectAsStateWithLifecycle()
    val equalizer by engine.equalizerState.collectAsStateWithLifecycle()
    val prefs by LocalUserPreferences.current.prefs.collectAsStateWithLifecycle(initialValue = UserPrefs())
    val prefsState = rememberUpdatedState(prefs)
    val engineState = rememberUpdatedState(engine)

    val accessibility = LocalAccessibilityManager.current
    val inputMode = LocalInputModeManager.current.inputMode
    val touchManager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var touchExploration by remember { mutableStateOf(touchManager?.isTouchExplorationEnabled == true) }
    var controlsFocused by remember { mutableStateOf(false) }
    var dockFocused by remember { mutableStateOf(false) }
    var dockHeightPx by remember { mutableIntStateOf(0) }
    DisposableEffect(touchManager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { touchExploration = it }
        touchManager?.addTouchExplorationStateChangeListener(listener)
        onDispose { touchManager?.removeTouchExplorationStateChangeListener(listener) }
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    // While locked, the unlock button shows briefly and comes back on any tap (MX-style).
    var unlockHint by remember { mutableIntStateOf(0) }
    var unlockVisible by remember { mutableStateOf(true) }
    LaunchedEffect(locked, unlockHint) {
        if (!locked) return@LaunchedEffect
        unlockVisible = true
        delay(2_500)
        unlockVisible = false
    }
    var sheet by remember { mutableStateOf(PlayerSheet.None) }
    var interaction by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }
    var boostVisible by remember { mutableStateOf(false) }
    var tapArmed by remember { mutableStateOf(false) }
    var tapToken by remember { mutableIntStateOf(0) }
    var doubleForward by remember { mutableStateOf(true) }
    var doubleSeconds by remember { mutableIntStateOf(0) }
    var doubleVisible by remember { mutableStateOf(false) }
    var doubleSerial by remember { mutableIntStateOf(0) }
    var levelBrightness by remember { mutableStateOf(true) }
    var levelFraction by remember { mutableFloatStateOf(0f) }
    var levelVisible by remember { mutableStateOf(false) }
    var playFlashVisible by remember { mutableStateOf(false) }
    var playFlashPlaying by remember { mutableStateOf(false) }
    var playFlashSerial by remember { mutableIntStateOf(0) }
    LaunchedEffect(playFlashSerial) {
        if (!playFlashVisible) return@LaunchedEffect
        delay(600)
        playFlashVisible = false
    }
    // Pinch zoom and pan of the picture only; reset whenever a new video starts.
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var zoomVisible by remember { mutableStateOf(false) }
    var zoomSerial by remember { mutableIntStateOf(0) }
    LaunchedEffect(zoomSerial) {
        if (!zoomVisible) return@LaunchedEffect
        delay(700)
        zoomVisible = false
    }
    LaunchedEffect(state.mediaUri) {
        zoom = 1f
        pan = Offset.Zero
    }
    var videoBoxSize by remember { mutableStateOf(IntSize.Zero) }
    // Volume above the system maximum: a LoudnessEnhancer on the player's session, and the
    // boost fraction (0..1) kept across swipes. Held here so lock and PiP don't drop the boost.
    val boostEnhancer = remember { arrayOf<LoudnessEnhancer?>(null) }
    val boostExtra = remember { floatArrayOf(0f) }
    DisposableEffect(state.audioSessionId) {
        onDispose {
            boostEnhancer[0]?.release()
            boostEnhancer[0] = null
        }
    }
    val haptics = LocalHapticFeedback.current

    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    var scrubOriginMs by remember { mutableLongStateOf(0L) }
    // Last sheet shown, kept so the exit animation still has content to draw.
    val lastSheet = remember { arrayOf(PlayerSheet.More) }
    val inPip = remember(configuration, context) {
        context.findActivity()?.isInPictureInPictureMode == true
    }

    LaunchedEffect(prefs) {
        engine.applyPrefs(prefs)
    }
    LaunchedEffect(queue.pendingUri, queue.items, queue.startIndex) {
        val pending = queue.pendingUri
        if (pending != null) {
            val title = queue.pendingTitle ?: pending.lastPathSegment.orEmpty()
            engine.playSingle(pending, title)
        } else if (queue.items.isNotEmpty()) {
            engine.playAll(queue.items, queue.startIndex)
        }
    }
    LaunchedEffect(state.videoWidth, state.videoHeight) {
        engine.host.setVideoSize(state.videoWidth, state.videoHeight)
    }
    LaunchedEffect(state.aspect) {
        engine.host.setAspectMode(state.aspect)
    }
    LaunchedEffect(controlsVisible, state.playing, sheet, interaction, locked, scrubbing, prefs.keepControlsVisible, touchExploration, inputMode, controlsFocused, dockFocused) {
        if (controlsVisible && state.playing && sheet == PlayerSheet.None && !locked && !scrubbing &&
            !prefs.keepControlsVisible && !touchExploration && inputMode != InputMode.Keyboard && !controlsFocused && !dockFocused) {
            delay(accessibility?.calculateRecommendedTimeoutMillis(3_000L, containsIcons = true, containsText = true, containsControls = true) ?: 3_000L)
            controlsVisible = false
        }
    }
    LaunchedEffect(doubleSerial) {
        if (!doubleVisible) return@LaunchedEffect
        delay(700)
        doubleVisible = false
    }
    LaunchedEffect(tapToken) {
        if (!tapArmed) return@LaunchedEffect
        delay(280)
        if (tapArmed) {
            tapArmed = false
            controlsVisible = !controlsVisible
        }
    }
    LaunchedEffect(prefs.rememberBrightness, prefs.brightness) {
        if (prefs.rememberBrightness && prefs.brightness >= 0f) {
            context.findActivity()?.let { setWindowBrightness(it, prefs.brightness) }
        }
    }

    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val window = activity?.window
        val controller = if (window != null) {
            WindowCompat.getInsetsController(window, window.decorView)
        } else {
            null
        }
        val previousBehavior = controller?.systemBarsBehavior
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (previousBehavior != null) controller.systemBarsBehavior = previousBehavior
        }
    }
    DisposableEffect(state.playing) {
        val window = context.findActivity()?.window
        if (state.playing) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    // Rotate button / More → Orientation override the preference for this viewing only.
    var orientationOverride by remember { mutableStateOf<OrientationLock?>(null) }
    val orientation = orientationOverride ?: prefs.orientation
    // Whatever the library had before the player opened (respects the system rotation lock).
    val entryOrientation = remember {
        context.findActivity()?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    DisposableEffect(orientation, state.videoWidth, state.videoHeight) {
        val activity = context.findActivity()
        val applied = resolveOrientation(orientation, state.videoWidth, state.videoHeight)
        activity?.requestedOrientation = applied
        onDispose {
            // Only undo our own lock; a newer player may already have set its own.
            if (activity?.requestedOrientation == applied) activity.requestedOrientation = entryOrientation
        }
    }

    // Ask for the notification permission while the user is looking at the player,
    // never from ON_STOP: a dialog launched while leaving the app is useless, and
    // the foreground service runs without it anyway (the notification is just hidden).
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    var askedNotificationPermission by remember { mutableStateOf(false) }
    LaunchedEffect(prefs.backgroundPlay, state.playing) {
        if (
            prefs.backgroundPlay &&
            state.playing &&
            !askedNotificationPermission &&
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            askedNotificationPermission = true
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (!engineState.value.ownsPlayback()) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_START -> {
                    ActivePlayback.backgroundWanted = false
                    // A start still in flight sees backgroundWanted=false and stops itself
                    // right after startForeground, so only stop a service that is running.
                    if (ActivePlayback.serviceRunning) {
                        context.stopService(Intent(context, PlaybackService::class.java))
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    val activity = context.findActivity()
                    if (activity?.isInPictureInPictureMode == true) return@LifecycleEventObserver
                    val currentPrefs = prefsState.value
                    val current = engineState.value
                    if (currentPrefs.backgroundPlay && current.player.isPlaying) {
                        ActivePlayback.backgroundWanted = true
                        if (!startPlaybackService(context)) {
                            ActivePlayback.backgroundWanted = false
                            current.pause()
                        }
                    } else {
                        current.pause()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val subtitleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) engine.loadExternalSubtitle(uri)
    }

    // null until DataStore answers, so returning users never see the guide flash.
    val guideSeen by remember(preferences) {
        preferences.prefs.map { it.gestureGuideSeen }
    }.collectAsStateWithLifecycle(initialValue = null)
    var guideVisible by remember { mutableStateOf(false) }
    LaunchedEffect(guideSeen, state.hasMedia) {
        if (guideSeen == false && state.hasMedia) guideVisible = true
    }
    val dismissGuide: () -> Unit = {
        guideVisible = false
        interaction++
        scope.launch { preferences.update { it.copy(gestureGuideSeen = true) } }
    }
    BackHandler(enabled = guideVisible) { dismissGuide() }

    BackHandler(enabled = sheet != PlayerSheet.None) {
        sheet = parentSheet(sheet) ?: PlayerSheet.None
    }

    val shownPosition = if (scrubbing) scrubMs else state.positionMs
    val seekThumb = rememberSeekThumbnail(
        uri = state.mediaUri,
        positionMs = scrubMs,
        active = scrubbing && !inPip,
        maxSize = if (landscape) 208.dp else 176.dp,
    )
    val showControls = controlsVisible && !locked && !inPip
    val title = state.title.ifBlank { stringResource(R.string.player_unknown_title) }
    val speedText = stringResource(R.string.player_speed_times, formatSpeed(prefs.longPressSpeed))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Controls float over the picture; the video surface never changes size
        // when they appear, so the frame doesn't jump on every tap.
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged { videoBoxSize = it },
            ) {
        AndroidView(
            // GL output letterboxes inside a full-screen surface; direct decoder output
            // fills its surface, so the surface itself takes the aspect placement.
            modifier = if (stats.gpu) Modifier.fillMaxSize() else Modifier.directPlacement(state.videoWidth, state.videoHeight, state.aspect),
            factory = { viewContext ->
                SurfaceView(viewContext).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            engine.attachDisplay(holder.surface)
                        }

                        override fun surfaceChanged(
                            holder: SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int,
                        ) {
                            engine.setDisplaySize(width, height)
                            engine.host.setDisplaySize(width, height)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            engine.attachDisplay(null)
                        }
                    })
                }
            },
            onRelease = { engine.attachDisplay(null) },
            // Zoom and pan move the surface view itself: its hardware layer follows the View matrix.
            update = { view ->
                view.scaleX = zoom
                view.scaleY = zoom
                view.translationX = pan.x
                view.translationY = pan.y
            },
        )
        // Lift cues above the bottom controls while they're visible so they never sit under the dock.
        val density = LocalDensity.current
        val subtitleLiftTarget = if (showControls && state.hasMedia) with(density) { dockHeightPx.toDp() } else 0.dp
        val subtitleLift by animateDpAsState(
            targetValue = subtitleLiftTarget,
            animationSpec = tween(if (prefs.reducePlayerMotion) 0 else 180),
            label = "subtitleLift",
        )
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(bottom = subtitleLift),
            factory = { viewContext ->
                SubtitleView(viewContext).apply {
                    setUserDefaultStyle()
                    setUserDefaultTextSize()
                    setViewType(SubtitleView.VIEW_TYPE_CANVAS)
                    isClickable = false
                    isFocusable = false
                }
            },
            update = { view ->
                view.setCues(state.cues)
                applySubtitleStyle(
                    view,
                    prefs.subtitleScale,
                    prefs.subtitleTextColor,
                    prefs.subtitleBackgroundColor,
                    prefs.subtitleEdge,
                    prefs.subtitlePosition,
                )
            },
        )

        if (!locked && !inPip) {
            val surfaceLabel = stringResource(R.string.player_a11y_video, title)
            val toggleLabel = stringResource(R.string.player_a11y_toggle_controls)
            val seekSeconds = prefs.doubleTapSeekSec.coerceIn(5, 60)
            val rewindLabel = pluralStringResource(R.plurals.player_a11y_rewind, seekSeconds, seekSeconds)
            val forwardLabel = pluralStringResource(R.plurals.player_a11y_forward, seekSeconds, seekSeconds)
            val playPauseLabel = stringResource(
                if (state.playing) R.string.player_pause else R.string.player_play,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Raw pointer gestures are invisible to TalkBack; expose the same
                    // intents as semantics so the core surface works with a screen reader.
                    .semantics {
                        contentDescription = surfaceLabel
                        onClick(label = toggleLabel) {
                            controlsVisible = !controlsVisible
                            interaction++
                            true
                        }
                        customActions = listOf(
                            CustomAccessibilityAction(playPauseLabel) {
                                engine.togglePlay()
                                true
                            },
                            CustomAccessibilityAction(rewindLabel) {
                                engine.seekBy(-seekSeconds * 1000L)
                                true
                            },
                            CustomAccessibilityAction(forwardLabel) {
                                engine.seekBy(seekSeconds * 1000L)
                                true
                            },
                        )
                    }
                    .videoGestures(
                        engine = engine,
                        prefs = prefs,
                        durationMs = state.durationMs,
                        positionMs = state.positionMs,
                        speed = state.speed,
                        zoomed = zoom != 1f,
                        audioSessionId = state.audioSessionId,
                        boostEnhancer = boostEnhancer,
                        boostExtra = boostExtra,
                        onZoom = { scaleDelta, panDelta ->
                            zoom = (zoom * scaleDelta).coerceIn(1f, 4f)
                            // Keep the picture on screen: pan can move it at most half of the overscan.
                            val limX = videoBoxSize.width * (zoom - 1f) / 2f
                            val limY = videoBoxSize.height * (zoom - 1f) / 2f
                            pan = if (zoom <= 1f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    (pan.x + panDelta.x).coerceIn(-limX, limX),
                                    (pan.y + panDelta.y).coerceIn(-limY, limY),
                                )
                            }
                            zoomVisible = true
                            zoomSerial++
                        },
                        onZoomReset = {
                            zoom = 1f
                            pan = Offset.Zero
                        },
                        onToggleControls = {
                            tapArmed = true
                            tapToken++
                        },
                        onCancelTap = {
                            tapArmed = false
                            tapToken++
                        },
                        onScrubStart = { origin ->
                            scrubbing = true
                            scrubMs = origin
                            scrubOriginMs = origin
                            controlsVisible = true
                            interaction++
                        },
                        onScrubMove = { scrubMs = it },
                        onScrubEnd = { target ->
                            engine.seekTo(target)
                            scrubbing = false
                        },
                        onDoubleSeek = { forward, seconds ->
                            // Keep tapping the same side to add up: +10 → +20 → +30.
                            doubleSeconds = if (doubleVisible && doubleForward == forward) {
                                doubleSeconds + seconds
                            } else {
                                seconds
                            }
                            doubleForward = forward
                            doubleVisible = true
                            doubleSerial++
                        },
                        onPlayToggled = {
                            playFlashPlaying = !state.playing
                            playFlashVisible = true
                            playFlashSerial++
                        },
                        onBoostChanged = { boostVisible = it },
                        onLevel = { brightness, fraction ->
                            levelBrightness = brightness
                            levelFraction = fraction
                            levelVisible = true
                        },
                        onLevelEnd = { brightness, value ->
                            levelVisible = false
                            if (brightness && prefs.rememberBrightness) {
                                scope.launch {
                                    preferences.update { current ->
                                        current.copy(brightness = value.coerceIn(0.01f, 1f))
                                    }
                                }
                            }
                        },
                    ),
            )
        }

        if (state.buffering && !showControls && !inPip && !locked) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = OnVideo.content,
            )
        }
        if (playFlashVisible && !inPip) {
            PlayFlash(playing = playFlashPlaying, modifier = Modifier.align(Alignment.Center))
        }
        if (doubleVisible && !inPip) {
            SeekHint(
                text = stringResource(
                    if (doubleForward) R.string.player_seek_forward else R.string.player_seek_back,
                    doubleSeconds,
                ),
                alignEnd = doubleForward,
            )
        }
        if (scrubbing && !inPip) {
            ScrubPreview(
                thumbnail = seekThumb,
                positionMs = scrubMs,
                durationMs = state.durationMs,
                deltaMs = scrubMs - scrubOriginMs,
                landscape = landscape,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (boostVisible && !inPip) {
            BoostPill(
                text = speedText,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = if (showControls) 64.dp else Space.xl),
            )
        }
        if (zoomVisible && !inPip) {
            BoostPill(
                text = "${(zoom * 100).roundToInt()}%",
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = if (showControls) 64.dp else Space.xl),
            )
        }
        if (levelVisible && !inPip) {
            LevelMeter(
                brightness = levelBrightness,
                fraction = levelFraction,
                modifier = Modifier.align(if (levelBrightness) Alignment.CenterStart else Alignment.CenterEnd),
            )
        }
        if (state.bookmarkRecoveryWarning && showControls && !inPip && !locked) {
            Text(
                text = stringResource(R.string.player_bookmark_recovery),
                color = OnVideo.content,
                modifier = Modifier.align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 64.dp, start = Space.l, end = Space.l)
                    .background(OnVideo.pill, GrokShapes.card)
                    .padding(Space.s),
            )
        }
        // Only when interpolation is downgraded (thermal, speed, HDR...); a matching pair is noise.
        if (showControls && state.hasMedia && !prefs.showHud && !inPip && !locked && stats.mode != stats.effectiveMode) {
            Text(
                text = stringResource(R.string.player_interp_summary, interpolationLabel(stats.mode), interpolationLabel(stats.effectiveMode)) +
                    (stats.fallbackReason?.let { " · ${fallbackLabel(it)}" } ?: ""),
                color = OnVideo.content,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(bottom = if (landscape) 112.dp else 164.dp, start = Space.l, end = Space.l)
                    .background(OnVideo.pill, GrokShapes.card)
                    .padding(Space.s),
            )
        }
        if (prefs.showHud && !inPip && !locked) {
            Hud(
                state = state,
                stats = stats,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(start = Space.l, top = if (showControls) 64.dp else Space.l),
            )
        }
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(if (prefs.reducePlayerMotion) 0 else 180)) + slideInVertically(tween(if (prefs.reducePlayerMotion) 0 else 200)) { -it / 3 },
            exit = fadeOut(tween(if (prefs.reducePlayerMotion) 0 else 160)) + slideOutVertically(tween(if (prefs.reducePlayerMotion) 0 else 180)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter).onFocusChanged { controlsFocused = it.hasFocus },
        ) {
            PlayerTopBar(
                title = displayTitle(title),
                quality = resolutionLabel(state.videoWidth, state.videoHeight)?.let { res ->
                    if (stats.contentFps > 1f) "$res · ${stats.contentFps.roundToInt()}fps" else res
                },
                onQuality = { scope.launch { preferences.update { it.copy(showHud = !it.showHud) } } },
                onBack = onBack,
                onRotate = {
                    // Flip to the other orientation and hold it (MX/VLC rotate button).
                    val next = if (landscape) OrientationLock.PORTRAIT else OrientationLock.LANDSCAPE
                    orientationOverride = next
                    Toast.makeText(context, orientationToast(context, next), Toast.LENGTH_SHORT).show()
                    interaction++
                },
                onMore = {
                    sheet = PlayerSheet.More
                    interaction++
                },
            )
        }
        if (locked && !inPip) {
            val lockedLabel = stringResource(R.string.player_locked_hint)
            val unlockLabel = stringResource(R.string.player_unlock)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // TalkBack taps are not pointer taps: expose "show unlock" as the click action.
                    .semantics {
                        contentDescription = lockedLabel
                        onClick(label = unlockLabel) {
                            unlockHint++
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown().consume()
                            unlockHint++
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                                if (event.changes.all { !it.pressed }) break
                            }
                        }
                    },
            )
            AnimatedVisibility(
                visible = unlockVisible,
                enter = fadeIn(tween(if (prefs.reducePlayerMotion) 0 else Motion.ENTER_MS)),
                exit = fadeOut(tween(if (prefs.reducePlayerMotion) 0 else Motion.EXIT_MS)),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(Space.l),
            ) {
                IconButton(
                    onClick = { locked = false },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(OnVideo.pill),
                ) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = stringResource(R.string.player_unlock),
                        tint = OnVideo.content,
                    )
                }
            }
        }
        val error = state.errorText
        if (!error.isNullOrBlank() && !inPip) {
            // 4001-4005: decoder init / query / decode failures and unsupported formats.
            val decoderIssue = state.errorCode in 4001..4005
            ErrorPanel(
                title = title,
                message = error,
                decoderIssue = decoderIssue,
                onRetry = { engine.retry() },
                onSoftwareRetry = if (decoderIssue && prefs.decoder != DecoderPreference.SOFTWARE) {
                    { scope.launch { preferences.update { it.copy(decoder = DecoderPreference.SOFTWARE) } } }
                } else {
                    null
                },
                onBack = onBack,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (!state.hasMedia && error.isNullOrBlank() && !state.buffering && !inPip) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(text = stringResource(R.string.player_nothing), color = TextPrimary)
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.player_back),
                        tint = TextPrimary,
                    )
                }
            }
        }
            }
            AnimatedVisibility(
                visible = showControls && state.hasMedia,
                enter = fadeIn(tween(if (prefs.reducePlayerMotion) 0 else 180)) + slideInVertically(tween(if (prefs.reducePlayerMotion) 0 else 200)) { it / 3 },
                exit = fadeOut(tween(if (prefs.reducePlayerMotion) 0 else 160)) + slideOutVertically(tween(if (prefs.reducePlayerMotion) 0 else 180)) { it / 3 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onFocusChanged { dockFocused = it.hasFocus }
                    .onSizeChanged { dockHeightPx = it.height },
            ) {
                val dockSeekSeconds = prefs.doubleTapSeekSec.coerceIn(5, 60)
                val dockActivity = context.findActivity() as? com.grokplayer.MainActivity
                PlaybackDock(
                    state = state,
                    shownPosition = shownPosition,
                    landscape = landscape,
                    interpolationMode = prefs.interpolationMode,
                    seekSeconds = dockSeekSeconds,
                    actions = DockActions(
                        onToggle = {
                            if (state.ended) {
                                engine.seekTo(0)
                                engine.play()
                            } else {
                                engine.togglePlay()
                            }
                            interaction++
                        },
                        onPrev = {
                            engine.previous()
                            interaction++
                        },
                        onNext = {
                            engine.next()
                            interaction++
                        },
                        onSeekBack = {
                            engine.seekBy(-dockSeekSeconds * 1000L)
                            interaction++
                        },
                        onSeekForward = {
                            engine.seekBy(dockSeekSeconds * 1000L)
                            interaction++
                        },
                        onLock = {
                            locked = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onScrub = { fraction ->
                            val duration = state.durationMs
                            if (duration > 0L) {
                                if (!scrubbing) scrubOriginMs = state.positionMs
                                scrubbing = true
                                scrubMs = (fraction * duration).toLong()
                                controlsVisible = true
                                interaction++
                            }
                        },
                        onScrubFinished = {
                            engine.seekTo(scrubMs)
                            scrubbing = false
                            interaction++
                        },
                        onScrubCancel = {
                            scrubbing = false
                            interaction++
                        },
                        onTracks = {
                            sheet = PlayerSheet.Tracks
                            interaction++
                        },
                        onInterpolation = {
                            sheet = PlayerSheet.Interpolation
                            interaction++
                        },
                        onPip = if (dockActivity?.canEnterPip == true) {
                            { dockActivity.enterPipNow() }
                        } else {
                            null
                        },
                        onSpeed = {
                            sheet = PlayerSheet.Speed
                            interaction++
                        },
                        onAspect = {
                            sheet = PlayerSheet.Aspect
                            interaction++
                        },
                    ),
                )
            }
        }
        val sheetOpen = sheet != PlayerSheet.None && !inPip
        if (sheetOpen) lastSheet[0] = sheet
        AnimatedVisibility(
            visible = sheetOpen,
            enter = fadeIn(tween(if (prefs.reducePlayerMotion) 0 else Motion.ENTER_MS)),
            exit = fadeOut(tween(if (prefs.reducePlayerMotion) 0 else Motion.EXIT_MS)),
        ) {
            val shown = lastSheet[0]
            val activity = context.findActivity() as? com.grokplayer.MainActivity
            Sheet(
                sheet = shown,
                engine = engine,
                state = state,
                equalizer = equalizer,
                interpolationMode = prefs.interpolationMode,
                more = MoreState(
                    showInfo = prefs.showHud,
                    sleepMinutes = state.sleepMinutes,
                    abA = state.abA,
                    repeatMode = state.repeatMode,
                    orientation = orientation,
                    canPip = activity?.canEnterPip == true,
                    decoder = prefs.decoder,
                    backgroundPlay = prefs.backgroundPlay,
                ),
                moreActions = MoreActions(
                    onToggleInfo = {
                        scope.launch { preferences.update { it.copy(showHud = !prefs.showHud) } }
                    },
                    onOpen = { sheet = it },
                    onCycleDecoder = {
                        scope.launch {
                            preferences.update {
                                it.copy(
                                    decoder = when (it.decoder) {
                                        DecoderPreference.AUTO -> DecoderPreference.HARDWARE
                                        DecoderPreference.HARDWARE -> DecoderPreference.SOFTWARE
                                        DecoderPreference.SOFTWARE -> DecoderPreference.AUTO
                                    },
                                )
                            }
                        }
                    },
                    onToggleBackground = {
                        scope.launch { preferences.update { it.copy(backgroundPlay = !it.backgroundPlay) } }
                    },
                    onScreenshot = {
                        sheet = PlayerSheet.None
                        engine.saveScreenshot(context) { ok ->
                            Toast.makeText(
                                context,
                                if (ok) R.string.player_screenshot_saved else R.string.player_screenshot_failed,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    onCycleRepeat = { engine.cycleRepeat() },
                    onCycleOrientation = {
                        val next = when (orientation) {
                            OrientationLock.SENSOR -> OrientationLock.LANDSCAPE
                            OrientationLock.LANDSCAPE -> OrientationLock.PORTRAIT
                            OrientationLock.PORTRAIT -> OrientationLock.VIDEO
                            OrientationLock.VIDEO -> OrientationLock.SENSOR
                        }
                        orientationOverride = next
                    },
                    onPip = {
                        sheet = PlayerSheet.None
                        activity?.enterPipNow()
                    },
                    onShowGuide = {
                        sheet = PlayerSheet.None
                        guideVisible = true
                    },
                ),
                landscape = landscape,
                modifier = Modifier.animateEnterExit(
                    enter = if (landscape) {
                        slideInHorizontally(tween(if (prefs.reducePlayerMotion) 0 else Motion.PANEL_MS)) { it }
                    } else {
                        slideInVertically(tween(if (prefs.reducePlayerMotion) 0 else Motion.PANEL_MS)) { it }
                    },
                    exit = if (landscape) {
                        slideOutHorizontally(tween(if (prefs.reducePlayerMotion) 0 else Motion.PANEL_MS)) { it }
                    } else {
                        slideOutVertically(tween(if (prefs.reducePlayerMotion) 0 else Motion.PANEL_MS)) { it }
                    },
                ),
                onPickInterpolation = { mode ->
                    engine.host.setMode(mode)
                    scope.launch { preferences.update { it.copy(interpolationMode = mode) } }
                    sheet = PlayerSheet.None
                },
                onDismiss = { sheet = PlayerSheet.None },
                // Sub-panels get a back arrow to the panel they were opened from.
                onBack = parentSheet(shown)?.let { parent -> { sheet = parent } },
                onOpenSubtitleStyle = { sheet = PlayerSheet.SubtitleStyle },
                prefs = prefs,
                onUpdatePrefs = { change -> scope.launch { preferences.update(change) } },
                onPickSubtitle = {
                    subtitleLauncher.launch(
                        arrayOf("text/*", "application/x-subrip", "application/octet-stream"),
                    )
                },
                queueItems = queue.items,
                queueIndex = engine.player.currentMediaItemIndex,
                onPickQueue = { index ->
                    engine.player.seekToDefaultPosition(index)
                    engine.player.play()
                    sheet = PlayerSheet.None
                },
            )
        }
        if (guideVisible && !inPip) {
            GestureGuide(
                seekSeconds = prefs.doubleTapSeekSec.coerceIn(5, 60),
                fastSpeed = formatSpeed(prefs.longPressSpeed),
                onDismiss = dismissGuide,
            )
        }
    }
}

@Composable
internal fun Modifier.videoGestures(
    engine: PlayerEngine,
    prefs: UserPrefs,
    durationMs: Long,
    positionMs: Long,
    speed: Float,
    zoomed: Boolean,
    boostEnhancer: Array<LoudnessEnhancer?>,
    boostExtra: FloatArray,
    audioSessionId: Int,
    onZoom: (scaleDelta: Float, panDelta: Offset) -> Unit,
    onZoomReset: () -> Unit,
    onToggleControls: () -> Unit,
    onCancelTap: () -> Unit,
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    onDoubleSeek: (Boolean, Int) -> Unit,
    onPlayToggled: () -> Unit,
    onBoostChanged: (Boolean) -> Unit,
    onLevel: (Boolean, Float) -> Unit,
    onLevelEnd: (Boolean, Float) -> Unit,
): Modifier {
    val playToggleState = rememberUpdatedState(onPlayToggled)
    val engineState = rememberUpdatedState(engine)
    val prefsState = rememberUpdatedState(prefs)
    val durationState = rememberUpdatedState(durationMs)
    val positionState = rememberUpdatedState(positionMs)
    val speedState = rememberUpdatedState(speed)
    val toggleState = rememberUpdatedState(onToggleControls)
    val cancelTapState = rememberUpdatedState(onCancelTap)
    val scrubStartState = rememberUpdatedState(onScrubStart)
    val scrubMoveState = rememberUpdatedState(onScrubMove)
    val scrubEndState = rememberUpdatedState(onScrubEnd)
    val doubleState = rememberUpdatedState(onDoubleSeek)
    val boostState = rememberUpdatedState(onBoostChanged)
    val levelState = rememberUpdatedState(onLevel)
    val levelEndState = rememberUpdatedState(onLevelEnd)
    val zoomedState = rememberUpdatedState(zoomed)
    val zoomState = rememberUpdatedState(onZoom)
    val zoomResetState = rememberUpdatedState(onZoomReset)
    val sessionState = rememberUpdatedState(audioSessionId)
    val haptics = LocalHapticFeedback.current
    val activity = LocalContext.current.findActivity()
    val audio = LocalContext.current.getSystemService(AudioManager::class.java)
    return pointerInput(Unit) {
        var lastTapAt = 0L
        var streakSide = 0
        var streakUntil = 0L
        var boosted = false
        var speedBefore = 1f
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val pointerId = down.id
                val origin = down.position
                val width = size.width.toFloat().coerceAtLeast(1f)
                val height = size.height.toFloat().coerceAtLeast(1f)
                val slop = viewConfiguration.touchSlop
                val longPressMs = viewConfiguration.longPressTimeoutMillis
                val startedAt = SystemClock.uptimeMillis()
                val prefsNow = prefsState.value
                val pos0 = positionState.value
                val dur0 = durationState.value
                speedBefore = speedState.value
                var mode = 0
                var brightBase = activity?.window?.attributes?.screenBrightness ?: -1f
                if (brightBase < 0f) brightBase = 0.5f
                var brightNow = brightBase
                val volumeMax = (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)
                val volumeBase = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                // A boost only exists while the system volume sits at its maximum.
                val volumeStart = volumeBase + (if (volumeBase >= volumeMax) boostExtra[0] * volumeMax else 0f)
                var pinchDistance = 0f
                var pinchCentroid = Offset.Zero
                var dragX = 0f
                var released = false
                while (!released) {
                    val elapsed = SystemClock.uptimeMillis() - startedAt
                    val wait = if (mode == 0 && !boosted) (longPressMs - elapsed).coerceAtLeast(0L) else null
                    val event = if (wait == null) {
                        awaitPointerEvent()
                    } else {
                        withTimeoutOrNull(wait) { awaitPointerEvent() }
                    }
                    if (event == null) {
                        boosted = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val fast = prefsState.value.longPressSpeed
                        engineState.value.setSpeed(fast)
                        engineState.value.host.setPlaybackSpeed(fast)
                        boostState.value(true)
                        continue
                    }
                    // Two fingers: pinch to zoom and pan. Taps and long press never fire after this.
                    val pressed = event.changes.filter { it.pressed }
                    if ((mode == 0 || mode == 4) && !boosted && pressed.size >= 2) {
                        val a = pressed[0].position
                        val b = pressed[1].position
                        val distance = (b - a).getDistance()
                        val centroid = (a + b) / 2f
                        if (mode != 4) {
                            mode = 4
                        } else if (pinchDistance > 0f && distance > 0f) {
                            zoomState.value(distance / pinchDistance, centroid - pinchCentroid)
                        }
                        pinchDistance = distance
                        pinchCentroid = centroid
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    val change = event.changes.firstOrNull { it.id == pointerId }
                        ?: event.changes.firstOrNull()
                        ?: continue
                    val dx = change.position.x - origin.x
                    val dy = change.position.y - origin.y
                    dragX = dx
                    if (mode == 0 && !boosted && (abs(dx) > slop || abs(dy) > slop)) {
                        mode = if (abs(dx) >= abs(dy)) 1 else if (origin.x < width / 2f) 2 else 3
                        if (mode == 1) {
                            scrubStartState.value(pos0)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        if (mode == 2) {
                            val current = activity?.window?.attributes?.screenBrightness ?: -1f
                            brightBase = if (current >= 0f) current else brightBase
                            brightNow = brightBase
                        }
                    }
                    when (mode) {
                        1 -> {
                            change.consume()
                            scrubMoveState.value(seekTarget(pos0, dur0, dx, width))
                        }
                        2 -> {
                            change.consume()
                            val next = (brightBase + (-dy / height)).coerceIn(0.01f, 1f)
                            brightNow = next
                            if (activity != null) setWindowBrightness(activity, next)
                            levelState.value(true, next)
                        }
                        3 -> {
                            change.consume()
                            val steps = ((-dy / height) * volumeMax).roundToInt()
                            val raw = volumeStart + steps
                            val target = raw.coerceIn(0f, volumeMax.toFloat()).roundToInt()
                            // Past the system maximum, the extra (up to +100%) comes from LoudnessEnhancer.
                            val extra = ((raw - volumeMax) / volumeMax).coerceIn(0f, 1f)
                            boostExtra[0] = extra
                            try {
                                audio?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                            } catch (_: RuntimeException) {
                            }
                            val gain = (extra * 1000f).roundToInt()
                            if (gain > 0 && boostEnhancer[0] == null && sessionState.value != 0) {
                                boostEnhancer[0] = try {
                                    LoudnessEnhancer(sessionState.value)
                                } catch (_: RuntimeException) {
                                    null
                                }
                            }
                            try {
                                boostEnhancer[0]?.setTargetGain(gain)
                                boostEnhancer[0]?.setEnabled(gain > 0)
                            } catch (_: RuntimeException) {
                            }
                            levelState.value(false, (target + extra * volumeMax) / volumeMax)
                        }
                    }
                    if (!change.pressed) {
                        released = true
                        change.consume()
                    }
                }
                when {
                    boosted -> {
                        boosted = false
                        engineState.value.setSpeed(speedBefore)
                        engineState.value.host.setPlaybackSpeed(speedBefore)
                        boostState.value(false)
                    }
                    mode == 1 -> scrubEndState.value(seekTarget(pos0, dur0, dragX, width))
                    mode == 2 -> levelEndState.value(true, brightNow)
                    mode == 3 -> levelEndState.value(false, 0f)
                    mode == 4 -> Unit
                    else -> {
                        val now = SystemClock.uptimeMillis()
                        val third = width / 3f
                        val side = when {
                            origin.x > width - third -> 1
                            origin.x < third -> -1
                            else -> 0
                        }
                        val seconds = prefsNow.doubleTapSeekSec.coerceIn(5, 60)
                        if (side != 0 && side == streakSide && now < streakUntil) {
                            // Within a seek streak every single tap on the same side seeks again.
                            cancelTapState.value()
                            engineState.value.seekBy(side * seconds * 1000L)
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            doubleState.value(side > 0, seconds)
                            streakUntil = now + SEEK_STREAK_MS
                            lastTapAt = 0L
                        } else if (lastTapAt != 0L && now - lastTapAt < 280L) {
                            cancelTapState.value()
                            if (side != 0) {
                                engineState.value.seekBy(side * seconds * 1000L)
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                doubleState.value(side > 0, seconds)
                                streakSide = side
                                streakUntil = now + SEEK_STREAK_MS
                            } else if (zoomedState.value) {
                                // Center third: double tap resets a zoom first.
                                zoomResetState.value()
                                streakSide = 0
                            } else {
                                // Center third: double tap toggles play / pause.
                                engineState.value.togglePlay()
                                playToggleState.value()
                                streakSide = 0
                            }
                            lastTapAt = 0L
                        } else {
                            streakSide = 0
                            lastTapAt = now
                            toggleState.value()
                        }
                    }
                }
            }
        } finally {
            if (boosted) {
                engineState.value.setSpeed(speedBefore)
                engineState.value.host.setPlaybackSpeed(speedBefore)
                boostState.value(false)
            }
        }
    }
}

internal fun seekTarget(originMs: Long, durationMs: Long, dx: Float, width: Float): Long {
    val span = when {
        durationMs <= 0L -> 60_000L
        durationMs < 180_000L -> durationMs
        else -> 180_000L
    }
    val delta = ((dx / width.coerceAtLeast(1f)) * span).toLong()
    val target = originMs + delta
    return if (durationMs > 0L) target.coerceIn(0L, durationMs) else target.coerceAtLeast(0L)
}

/**
 * Returns false when the system refuses the start (API 31+ background-start
 * restrictions throw ForegroundServiceStartNotAllowedException, an
 * IllegalStateException), so the caller can pause instead of crashing.
 */
internal fun startPlaybackService(context: Context): Boolean = try {
    ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java))
    true
} catch (_: IllegalStateException) {
    false
} catch (_: SecurityException) {
    false
}

/** Bottom padding fractions for the low / middle / high subtitle positions. */
internal val SubtitleBottomFractions = floatArrayOf(0.05f, 0.12f, 0.2f)

/**
 * Size scales on top of the user's system caption scale. Text color, background box and
 * edge style come from the user's prefs and replace the system caption look.
 */
internal fun applySubtitleStyle(
    view: SubtitleView,
    scale: Float,
    textColor: Int,
    backgroundColor: Int,
    edge: Int,
    position: Int,
) {
    val captioning = view.context.getSystemService(android.view.accessibility.CaptioningManager::class.java)
    val systemScale = if (captioning?.isEnabled == true) captioning.fontScale else 1f
    view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * systemScale * scale.coerceIn(0.5f, 2.5f))
    val edgeType = when (edge) {
        1 -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
        2 -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
        else -> CaptionStyleCompat.EDGE_TYPE_NONE
    }
    view.setStyle(
        CaptionStyleCompat(
            textColor,
            backgroundColor,
            android.graphics.Color.TRANSPARENT,
            edgeType,
            android.graphics.Color.BLACK,
            null,
        ),
    )
    view.setBottomPaddingFraction(SubtitleBottomFractions[position.coerceIn(0, 2)])
}

internal fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

internal fun setWindowBrightness(activity: Activity, value: Float) {
    val attrs = activity.window.attributes
    attrs.screenBrightness = value.coerceIn(0.01f, 1f)
    activity.window.attributes = attrs
}

internal fun formatTime(ms: Long): String {
    val safe = ms.coerceAtLeast(0L) / 1000L
    val hours = safe / 3600L
    val minutes = (safe % 3600L) / 60L
    val seconds = safe % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

internal fun formatSpeed(speed: Float): String {
    val rounded = (speed * 100f).roundToInt() / 100f
    val asInt = rounded.toInt()
    return if (abs(rounded - asInt) < 0.001f) {
        asInt.toString()
    } else {
        String.format(java.util.Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
    }
}

/** Lays the surface out as the whole (possibly cropped) frame for [AspectLayout] placement. */
private fun Modifier.directPlacement(videoW: Int, videoH: Int, aspect: AspectMode) = layout { measurable, constraints ->
    val viewW = constraints.maxWidth
    val viewH = constraints.maxHeight
    val p = AspectLayout.place(viewW, viewH, videoW, videoH, aspect)
    val fullW = (p.viewportW / (p.cropU1 - p.cropU0)).roundToInt().coerceAtLeast(1)
    val fullH = (p.viewportH / (p.cropV1 - p.cropV0)).roundToInt().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(fullW, fullH))
    layout(viewW, viewH) {
        placeable.place(p.viewportX - (p.cropU0 * fullW).roundToInt(), p.viewportY - (p.cropV0 * fullH).roundToInt())
    }
}
