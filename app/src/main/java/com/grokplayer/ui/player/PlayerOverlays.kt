package com.grokplayer.ui.player

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokplayer.R
import com.grokplayer.ui.theme.AccentSoft
import com.grokplayer.ui.theme.AccentWarm
import com.grokplayer.ui.theme.Danger
import com.grokplayer.ui.theme.GrokShapes
import com.grokplayer.ui.theme.OnVideo
import com.grokplayer.ui.theme.Space
import com.grokplayer.ui.theme.SurfaceHigh
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary
import kotlin.math.abs
import kotlin.math.roundToInt

/** Tabular digits so times don't jitter while they change. */
internal fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
internal fun fallbackLabel(reason: String): String = when (reason) {
    "thermal" -> stringResource(R.string.player_modebar_reason_thermal)
    else -> reason
}

/** First-run coach overlay; also reachable from More → Gesture guide. */
@Composable
internal fun GestureGuide(seekSeconds: Int, fastSpeed: String, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            // Swallow touches so the video underneath doesn't react while reading.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                        if (event.changes.all { !it.pressed }) break
                    }
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(Space.l),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.player_guide_title),
                color = TextPrimary,
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(modifier = Modifier.height(Space.l))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                GuideZone(
                    title = stringResource(R.string.player_guide_zone_left),
                    lines = listOf(
                        stringResource(R.string.player_guide_double_back, seekSeconds),
                        stringResource(R.string.player_guide_brightness),
                    ),
                    modifier = Modifier.weight(1f),
                )
                GuideZone(
                    title = stringResource(R.string.player_guide_zone_center),
                    lines = listOf(
                        stringResource(R.string.player_guide_tap),
                        stringResource(R.string.player_guide_double_center),
                        stringResource(R.string.player_guide_hold, fastSpeed),
                    ),
                    modifier = Modifier.weight(1f),
                )
                GuideZone(
                    title = stringResource(R.string.player_guide_zone_right),
                    lines = listOf(
                        stringResource(R.string.player_guide_double_forward, seekSeconds),
                        stringResource(R.string.player_guide_volume),
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(Space.s))
            GuideZone(
                title = stringResource(R.string.player_guide_zone_anywhere),
                lines = listOf(stringResource(R.string.player_guide_swipe_seek)),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(Space.l))
            Button(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(text = stringResource(R.string.player_guide_ok))
            }
        }
    }
}

@Composable
internal fun GuideZone(title: String, lines: List<String>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(GrokShapes.card)
            .background(SurfaceHigh.copy(alpha = 0.85f))
            .padding(Space.m)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(text = title, color = AccentSoft, style = MaterialTheme.typography.labelLarge)
        Spacer(modifier = Modifier.height(Space.xs))
        lines.forEach { line ->
            Text(
                text = line,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
    }
}

/** Double-tap feedback: half-disc on the tapped side, flowing chevrons and the accumulated jump. */
@Composable
internal fun SeekHint(text: String, alignEnd: Boolean) {
    val transition = rememberInfiniteTransition(label = "seekHint")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 600), RepeatMode.Restart),
        label = "chevrons",
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.4f)
                .align(if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.height * 0.72f
                val cx = if (alignEnd) size.width + radius * 0.35f else -radius * 0.35f
                drawCircle(color = OnVideo.subtle, radius = radius, center = Offset(cx, size.height / 2f))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(modifier = Modifier.rotate(if (alignEnd) 0f else 180f)) {
                    repeat(3) { index ->
                        // The lit chevron walks outward: ▶▷▷ → ▷▶▷ → ▷▷▶.
                        val lit = 1f - (abs(phase - index - 0.5f)).coerceIn(0f, 1f)
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = OnVideo.content.copy(alpha = 0.3f + 0.7f * lit),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Text(
                    text = text,
                    color = OnVideo.content,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                )
            }
        }
    }
}

/** Brightness / volume: edge pill with a white bar and the value as a number. */
@Composable
internal fun LevelMeter(brightness: Boolean, fraction: Float, modifier: Modifier) {
    val value = fraction.coerceIn(0f, 1f)
    // Above 1 is the volume boost past the system maximum: warm tint and a percent over 100.
    val boosted = fraction > 1f
    val tint = if (boosted) AccentWarm else OnVideo.content
    Column(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = Space.xl)
            .width(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(OnVideo.pill)
            .padding(vertical = Space.m),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = if (brightness) Icons.Filled.BrightnessHigh else Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = stringResource(if (brightness) R.string.player_brightness else R.string.player_volume),
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.height(Space.s))
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(120.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(OnVideo.track),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(value)
                    .background(tint),
            )
        }
        Spacer(modifier = Modifier.height(Space.s))
        Text(
            text = if (boosted) "${(fraction * 100f).roundToInt()}%" else (value * 100f).roundToInt().toString(),
            color = OnVideo.content,
            style = MaterialTheme.typography.labelMedium.tabular(),
        )
    }
}

/** Long-press speed boost: top-centre pill ("▶▶ 2×"), readable over any picture. */
@Composable
internal fun BoostPill(text: String, modifier: Modifier) {
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(OnVideo.pill)
            .padding(start = Space.m, end = Space.l),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Icon(Icons.Filled.FastForward, contentDescription = null, tint = OnVideo.content, modifier = Modifier.size(20.dp))
        Text(text = text, color = OnVideo.content, style = MaterialTheme.typography.labelLarge)
    }
}

/** Seek-drag card: preview frame, target time / length and the jump size. */
@Composable
internal fun ScrubPreview(
    thumbnail: ImageBitmap?,
    positionMs: Long,
    durationMs: Long,
    deltaMs: Long,
    landscape: Boolean,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .clip(GrokShapes.panel)
            .background(OnVideo.pill)
            .padding(Space.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .sizeIn(
                        maxWidth = if (landscape) 208.dp else 176.dp,
                        maxHeight = if (landscape) 117.dp else 132.dp,
                    )
                    .aspectRatio(thumbnail.width.toFloat() / thumbnail.height.coerceAtLeast(1))
                    .clip(GrokShapes.thumb),
            )
            Spacer(modifier = Modifier.height(Space.xs))
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.padding(horizontal = Space.s),
        ) {
            Text(
                text = formatTime(positionMs),
                color = OnVideo.content,
                style = MaterialTheme.typography.titleLarge.tabular(),
            )
            if (durationMs > 0L) {
                Text(
                    text = " / " + formatTime(durationMs),
                    color = OnVideo.contentMuted,
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
        Text(
            text = (if (deltaMs >= 0L) "+" else "−") + formatTime(abs(deltaMs)),
            color = AccentSoft,
            style = MaterialTheme.typography.labelLarge.tabular(),
            modifier = Modifier.padding(bottom = Space.xs),
        )
    }
}

/** Centre flash after a double-tap play/pause. */
@Composable
internal fun PlayFlash(playing: Boolean, modifier: Modifier) {
    Box(
        modifier = modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(OnVideo.pill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (playing) Icons.Filled.PlayArrow else Icons.Filled.Pause,
            contentDescription = null,
            tint = OnVideo.content,
            modifier = Modifier.size(40.dp),
        )
    }
}

@Composable
internal fun Hud(
    state: com.grokplayer.player.PlayerUiState,
    stats: com.grokplayer.interp.InterpStats,
    modifier: Modifier,
) {
    val none = stringResource(R.string.player_hud_none)
    val resolution = if (state.videoWidth > 0 && state.videoHeight > 0) {
        "${state.videoWidth}×${state.videoHeight}"
    } else {
        none
    }
    Column(
        modifier = modifier
            .clip(GrokShapes.card)
            .background(OnVideo.pill)
            .padding(horizontal = Space.m, vertical = Space.s),
    ) {
        HudLine(stringResource(R.string.player_hud_resolution), resolution)
        HudLine(
            stringResource(R.string.player_hud_path),
            stringResource(if (stats.gpu) R.string.player_hud_path_gpu else R.string.player_hud_path_direct),
        )
        HudLine(stringResource(R.string.player_hud_video), state.videoMime ?: none)
        HudLine(stringResource(R.string.player_hud_audio), state.audioMime ?: none)
        HudLine(stringResource(R.string.player_hud_speed), stringResource(R.string.player_speed_times, formatSpeed(state.speed)))
        HudLine(stringResource(R.string.player_hud_interp), interpolationLabel(stats.mode))
        HudLine(stringResource(R.string.player_hud_effective), interpolationLabel(stats.effectiveMode))
        HudText(
            stringResource(
                R.string.player_hud_interp_counts,
                stats.inputFrameCount,
                stats.intermediateFrameCount,
                stats.missedFrameCount,
                interpolationLabel(stats.renderMode),
            ),
        )
        HudLine(stringResource(R.string.player_hud_content_fps), fpsText(stats.contentFps))
        HudLine(stringResource(R.string.player_hud_displayed_fps), fpsText(stats.displayedFps))
        HudLine(stringResource(R.string.player_hud_output_fps), fpsText(stats.outputFps))
        HudLine(stringResource(R.string.player_hud_latency), stringResource(R.string.player_hud_latency_ms, stats.latencyMs))
        HudLine(stringResource(R.string.player_hud_fallback), stats.fallbackReason?.let { fallbackLabel(it) } ?: none)
    }
}

@Composable
internal fun HudLine(label: String, value: String) = HudText("$label  $value")

@Composable
private fun HudText(text: String) {
    // labelSmall is 11sp on a 16sp line; monospace keeps the columns aligned.
    Text(
        text = text,
        color = OnVideo.content,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 15.sp),
    )
}

@Composable
internal fun ErrorPanel(
    title: String,
    message: String,
    decoderIssue: Boolean,
    onRetry: () -> Unit,
    onSoftwareRetry: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(Space.xxl)
            .widthIn(max = 420.dp)
            .clip(GrokShapes.panel)
            .background(SurfaceHigh)
            .padding(Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.player_error_title), color = Danger, style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(Space.xs))
        Text(
            text = title,
            color = TextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(Space.s))
        Text(
            text = if (decoderIssue) stringResource(R.string.player_error_decoder_hint) else message,
            color = TextMuted,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(Space.l))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.player_error_library)) }
            if (onSoftwareRetry == null) {
                Button(onClick = onRetry) { Text(stringResource(R.string.player_retry)) }
            } else {
                OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.player_retry)) }
            }
        }
        if (onSoftwareRetry != null) {
            Spacer(modifier = Modifier.height(Space.s))
            Button(onClick = onSoftwareRetry) { Text(stringResource(R.string.player_error_software_retry)) }
        }
    }
}
