package com.grokplayer.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.grokplayer.R
import com.grokplayer.domain.AspectMode
import com.grokplayer.domain.InterpolationMode
import com.grokplayer.player.PlayerUiState
import com.grokplayer.ui.theme.Accent
import com.grokplayer.ui.theme.AccentSoft
import com.grokplayer.ui.theme.AccentTint
import com.grokplayer.ui.theme.OnVideo
import com.grokplayer.ui.theme.Space
import kotlin.math.abs

/** Top bar over the video: back · title · audio & subtitles · more. White on a black fade. */
@Composable
internal fun PlayerTopBar(
    title: String,
    onBack: () -> Unit,
    onTracks: () -> Unit,
    onMore: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to OnVideo.scrim, 1f to Color.Transparent))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(start = Space.xs, end = Space.xs, top = Space.xs, bottom = Space.xl),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ChromeIcon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.player_back), onBack)
            Text(
                text = title,
                color = OnVideo.content,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = Space.xs),
            )
            ChromeIcon(Icons.Filled.ClosedCaption, stringResource(R.string.player_tracks), onTracks)
            ChromeIcon(Icons.Filled.MoreVert, stringResource(R.string.player_more), onMore)
        }
    }
}

/** Callbacks from the dock, grouped so the two layouts share one signature. */
internal class DockActions(
    val onToggle: () -> Unit,
    val onPrev: () -> Unit,
    val onNext: () -> Unit,
    val onLock: () -> Unit,
    val onRotate: () -> Unit,
    val onScrub: (Float) -> Unit,
    val onScrubFinished: () -> Unit,
    val onScrubCancel: () -> Unit,
    val onInterpolation: () -> Unit,
    val onSpeed: () -> Unit,
    val onAspect: () -> Unit,
)

/**
 * Bottom controls (design-review option A).
 * Landscape: full-width timeline, then [lock · rotate] | [prev · play · next] | [state pills].
 * Portrait: state pills, timeline, then lock · prev · play · next · rotate.
 */
@Composable
internal fun PlaybackDock(
    state: PlayerUiState,
    shownPosition: Long,
    landscape: Boolean,
    interpolationMode: InterpolationMode,
    actions: DockActions,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 1f to OnVideo.scrim))
            // Eat taps on the dock's empty areas so they don't toggle the controls away.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(
                start = Space.l,
                end = Space.l,
                top = if (landscape) Space.xl else Space.xxl,
                bottom = if (landscape) Space.xs else Space.l,
            ),
    ) {
        if (landscape) {
            TimelineRow(state, shownPosition, actions)
            Box(modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Row(modifier = Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                    ChromeIcon(Icons.Filled.LockOpen, stringResource(R.string.player_lock), actions.onLock)
                    ChromeIcon(Icons.Filled.ScreenRotation, stringResource(R.string.player_rotate), actions.onRotate)
                }
                Row(modifier = Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                    ChromeIcon(Icons.Filled.SkipPrevious, stringResource(R.string.player_previous), actions.onPrev, iconSize = 32.dp)
                    PlayPauseButton(state, actions.onToggle, size = 56.dp, modifier = Modifier.padding(horizontal = Space.m))
                    ChromeIcon(Icons.Filled.SkipNext, stringResource(R.string.player_next), actions.onNext, iconSize = 32.dp)
                }
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    StatePills(interpolationMode, state.speed, state.aspect, actions)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                StatePills(interpolationMode, state.speed, state.aspect, actions)
            }
            TimelineRow(state, shownPosition, actions)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ChromeIcon(Icons.Filled.LockOpen, stringResource(R.string.player_lock), actions.onLock)
                ChromeIcon(Icons.Filled.SkipPrevious, stringResource(R.string.player_previous), actions.onPrev, iconSize = 32.dp)
                PlayPauseButton(state, actions.onToggle, size = 64.dp)
                ChromeIcon(Icons.Filled.SkipNext, stringResource(R.string.player_next), actions.onNext, iconSize = 32.dp)
                ChromeIcon(Icons.Filled.ScreenRotation, stringResource(R.string.player_rotate), actions.onRotate)
            }
        }
    }
}

/** "Interpolation off" · "1.5×" · "Fit" — accent tint only when not at the default. */
@Composable
private fun StatePills(
    interpolationMode: InterpolationMode,
    speed: Float,
    aspect: AspectMode,
    actions: DockActions,
) {
    StatePill(
        icon = Icons.Filled.SlowMotionVideo,
        label = stringResource(
            if (interpolationMode == InterpolationMode.OFF) R.string.player_interp_chip_off else interpolationLabelId(interpolationMode),
        ),
        description = stringResource(R.string.player_interpolation),
        highlighted = interpolationMode != InterpolationMode.OFF,
        onClick = actions.onInterpolation,
    )
    StatePill(
        icon = Icons.Filled.Speed,
        label = stringResource(R.string.player_speed_times, formatSpeed(speed)),
        description = stringResource(R.string.player_speed),
        highlighted = abs(speed - 1f) > 0.01f,
        onClick = actions.onSpeed,
    )
    StatePill(
        icon = Icons.Filled.AspectRatio,
        label = stringResource(aspectLabelId(aspect)),
        description = stringResource(R.string.player_aspect),
        highlighted = aspect != AspectMode.FIT,
        onClick = actions.onAspect,
    )
}

@Composable
private fun StatePill(
    icon: ImageVector,
    label: String,
    description: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (highlighted) AccentSoft else OnVideo.content
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$description: $label" },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (highlighted) AccentTint else OnVideo.subtle)
                .padding(start = Space.s, end = Space.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(text = label, color = tint, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** Elapsed · timeline · length (tap the length to show the remaining time instead). */
@Composable
private fun TimelineRow(state: PlayerUiState, shownPosition: Long, actions: DockActions) {
    var showRemaining by rememberSaveable { mutableStateOf(false) }
    val duration = state.durationMs.coerceAtLeast(0L)
    val timeStyle = MaterialTheme.typography.labelMedium.tabular()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = formatTime(shownPosition),
            color = OnVideo.content,
            style = timeStyle,
            modifier = Modifier.widthIn(min = 40.dp),
        )
        VideoTimeline(
            positionMs = shownPosition,
            durationMs = duration,
            bufferedMs = state.bufferedMs,
            onScrub = actions.onScrub,
            onScrubFinished = actions.onScrubFinished,
            onScrubCancel = actions.onScrubCancel,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = Space.s),
        )
        val endText = when {
            duration <= 0L -> "--:--"
            showRemaining -> "−" + formatTime((duration - shownPosition).coerceAtLeast(0L))
            else -> formatTime(duration)
        }
        Box(
            modifier = Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = 48.dp)
                .clickable(
                    enabled = duration > 0L,
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.player_a11y_time_toggle),
                ) { showRemaining = !showRemaining },
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(text = endText, color = OnVideo.content, style = timeStyle, textAlign = TextAlign.End)
        }
    }
}

/**
 * Video timeline: 3dp track (4dp while dragging), buffered range, accent progress and a
 * 12dp knob that grows to 18dp under the finger. 48dp touch height; TalkBack can set it.
 */
@Composable
internal fun VideoTimeline(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    modifier: Modifier = Modifier,
    onScrubCancel: () -> Unit = {},
) {
    val enabled = durationMs > 0L
    val fraction = if (!enabled) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val buffered = if (!enabled) 0f else (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f)
    var dragging by remember { mutableStateOf(false) }
    val scrub by rememberUpdatedState(onScrub)
    val finish by rememberUpdatedState(onScrubFinished)
    val cancel by rememberUpdatedState(onScrubCancel)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val seekLabel = stringResource(R.string.player_seek)
    val seekState = stringResource(R.string.player_a11y_position, formatTime(positionMs), formatTime(durationMs))
    val accent = Accent
    Canvas(
        modifier = modifier
            .height(48.dp)
            .semantics {
                contentDescription = seekLabel
                if (enabled) {
                    stateDescription = seekState
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress { target ->
                        scrub(target.coerceIn(0f, 1f))
                        finish()
                        true
                    }
                }
            }
            .then(
                if (!enabled) {
                    Modifier
                } else {
                    Modifier.pointerInput(rtl) {
                        fun at(x: Float): Float {
                            val f = (x / size.width).coerceIn(0f, 1f)
                            return if (rtl) 1f - f else f
                        }
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            dragging = true
                            scrub(at(down.position.x))
                            var completed = false
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    scrub(at(change.position.x))
                                }
                                completed = true
                            } finally {
                                // Cancelled (layout swap on rotation, duration lost, bar removed):
                                // drop the scrub without seeking so the preview never sticks.
                                dragging = false
                                if (completed) finish() else cancel()
                            }
                        }
                    }
                },
            ),
    ) {
        val track = (if (dragging) 4.dp else 3.dp).toPx()
        val knob = (if (dragging) 9.dp else 6.dp).toPx()
        val y = size.height / 2f
        val radius = CornerRadius(track / 2f)
        fun span(from: Float, to: Float): Pair<Float, Float> =
            if (rtl) (size.width * (1f - to)) to (size.width * (1f - from)) else (size.width * from) to (size.width * to)
        drawRoundRect(
            color = OnVideo.track.copy(alpha = if (enabled) OnVideo.track.alpha else 0.12f),
            topLeft = Offset(0f, y - track / 2f),
            size = Size(size.width, track),
            cornerRadius = radius,
        )
        if (!enabled) return@Canvas
        val (bs, be) = span(0f, buffered)
        drawRoundRect(OnVideo.buffered, Offset(bs, y - track / 2f), Size(be - bs, track), radius)
        val (ps, pe) = span(0f, fraction)
        drawRoundRect(accent, Offset(ps, y - track / 2f), Size(pe - ps, track), radius)
        drawCircle(accent, radius = knob, center = Offset(if (rtl) ps else pe, y))
    }
}

@Composable
internal fun ChromeIcon(icon: ImageVector, description: String, onClick: () -> Unit, iconSize: Dp = 24.dp) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = description, tint = OnVideo.content, modifier = Modifier.size(iconSize))
    }
}

@Composable
internal fun PlayPauseButton(
    state: PlayerUiState,
    onToggle: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val description = when {
        state.ended -> stringResource(R.string.player_replay)
        state.playing -> stringResource(R.string.player_pause)
        else -> stringResource(R.string.player_play)
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(OnVideo.playButton)
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (state.buffering && !state.ended) {
            CircularProgressIndicator(
                modifier = Modifier.size(size * 0.45f),
                color = OnVideo.content,
                strokeWidth = 3.dp,
            )
        } else {
            val icon = when {
                state.ended -> Icons.Filled.Replay
                state.playing -> Icons.Filled.Pause
                else -> Icons.Filled.PlayArrow
            }
            Icon(icon, contentDescription = null, tint = OnVideo.content, modifier = Modifier.size(size * 0.62f))
        }
    }
}
