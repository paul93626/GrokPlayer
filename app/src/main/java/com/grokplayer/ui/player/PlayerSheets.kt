package com.grokplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import com.grokplayer.R
import com.grokplayer.domain.AspectMode
import com.grokplayer.domain.DecoderPreference
import com.grokplayer.domain.InterpolationMode
import com.grokplayer.domain.OrientationLock
import com.grokplayer.domain.UserPrefs
import com.grokplayer.domain.VideoItem
import com.grokplayer.player.EqBand
import com.grokplayer.player.PlayerEngine
import com.grokplayer.player.PlayerTrack
import com.grokplayer.ui.SubtitleBackgrounds
import com.grokplayer.ui.SubtitleEdges
import com.grokplayer.ui.SubtitlePositions
import com.grokplayer.ui.SubtitleScales
import com.grokplayer.ui.SubtitleTextColors
import com.grokplayer.ui.components.GrokChoiceChip
import com.grokplayer.ui.components.displayTitle
import com.grokplayer.ui.theme.Accent
import com.grokplayer.ui.theme.AccentSoft
import com.grokplayer.ui.theme.AccentTint
import com.grokplayer.ui.theme.Danger
import com.grokplayer.ui.theme.GrokShapes
import com.grokplayer.ui.theme.MinTouch
import com.grokplayer.ui.theme.Radius
import com.grokplayer.ui.theme.Space
import com.grokplayer.ui.theme.SurfaceInk
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SPEED_MIN = 0.5f
private const val SPEED_MAX = 4f
private const val SPEED_STEP = 0.05f

/** Everything the More grid shows as state, gathered by the screen. */
internal data class MoreState(
    val showInfo: Boolean,
    val sleepMinutes: Int,
    val abA: Long?,
    val repeatMode: Int,
    val orientation: OrientationLock,
    val canPip: Boolean,
    val decoder: DecoderPreference,
    val backgroundPlay: Boolean,
)

internal class MoreActions(
    val onToggleInfo: () -> Unit,
    val onOpen: (PlayerSheet) -> Unit,
    val onCycleRepeat: () -> Unit,
    val onCycleOrientation: () -> Unit,
    val onCycleDecoder: () -> Unit,
    val onToggleBackground: () -> Unit,
    val onScreenshot: () -> Unit,
    val onPip: () -> Unit,
    val onShowGuide: () -> Unit,
)

@Composable
internal fun Sheet(
    sheet: PlayerSheet,
    engine: PlayerEngine,
    state: com.grokplayer.player.PlayerUiState,
    equalizer: com.grokplayer.player.EqualizerUi,
    interpolationMode: InterpolationMode,
    more: MoreState,
    moreActions: MoreActions,
    landscape: Boolean,
    modifier: Modifier,
    onPickInterpolation: (InterpolationMode) -> Unit,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)?,
    onPickSubtitle: () -> Unit,
    onOpenSubtitleStyle: () -> Unit,
    prefs: UserPrefs,
    onUpdatePrefs: ((UserPrefs) -> UserPrefs) -> Unit,
    queueItems: List<VideoItem>,
    queueIndex: Int,
    onPickQueue: (Int) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(onClick = onDismiss),
        )
        // Landscape: a right-hand side panel so the picture stays visible. Portrait: a bottom sheet.
        val panelShape = if (landscape) {
            RoundedCornerShape(topStart = Radius.panel, bottomStart = Radius.panel)
        } else {
            GrokShapes.sheetTop
        }
        Column(
            modifier = Modifier
                .align(if (landscape) Alignment.CenterEnd else Alignment.BottomCenter)
                .then(
                    if (landscape) {
                        Modifier
                            .fillMaxHeight()
                            .width(380.dp)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 560.dp)
                    },
                )
                .then(modifier)
                .clip(panelShape)
                .background(SurfaceInk)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        if (landscape) {
                            WindowInsetsSides.End + WindowInsetsSides.Vertical
                        } else {
                            WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                        },
                    ),
                )
                .padding(start = Space.xl, end = Space.s, top = Space.s, bottom = Space.l),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.padding(end = Space.xs)) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.player_back),
                            tint = TextMuted,
                        )
                    }
                }
                Text(
                    text = stringResource(sheetTitle(sheet)),
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.player_close), tint = TextMuted)
                }
            }
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(end = Space.l, top = Space.s),
            ) {
                when (sheet) {
                    PlayerSheet.Speed -> SpeedSheet(state.speed) { speed ->
                        engine.setSpeed(speed)
                        engine.host.setPlaybackSpeed(speed)
                    }
                    PlayerSheet.Aspect -> AspectSheet(state.aspect) { mode -> engine.setAspect(mode) }
                    PlayerSheet.Interpolation -> InterpolationSheet(interpolationMode, onPickInterpolation)
                    PlayerSheet.Tracks -> TracksSheet(engine, state.tracksGeneration, onPickSubtitle, onOpenSubtitleStyle, state.subtitleDelayMs) { engine.setSubtitleDelay(it) }
                    PlayerSheet.Equalizer -> EqualizerSheet(equalizer, engine)
                    PlayerSheet.Sleep -> SleepSheet(state.sleepMinutes) { engine.setSleepMinutes(it) }
                    PlayerSheet.Ab -> AbSheet(state, engine)
                    PlayerSheet.SubtitleStyle -> SubtitleStyleSheet(prefs, onUpdatePrefs)
                    PlayerSheet.More -> MoreSheet(more, moreActions)
                    PlayerSheet.Queue -> QueueSheet(queueItems, queueIndex, onPickQueue)
                    PlayerSheet.None -> Unit
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = TextMuted,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(top = Space.m, bottom = Space.xs),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SpeedSheet(current: Float, onPick: (Float) -> Unit) {
    val label = stringResource(R.string.player_speed_times, formatSpeed(current))
    val speedDescription = stringResource(R.string.player_speed)
    val pick: (Float) -> Unit = { value -> onPick(snapSpeed(value)) }
    Text(
        text = label,
        color = TextPrimary,
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = { pick(current - SPEED_STEP) }, enabled = current > SPEED_MIN + 0.001f) {
            Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.player_speed_slower), tint = TextPrimary)
        }
        Slider(
            value = current.coerceIn(SPEED_MIN, SPEED_MAX),
            onValueChange = pick,
            valueRange = SPEED_MIN..SPEED_MAX,
            steps = ((SPEED_MAX - SPEED_MIN) / SPEED_STEP).roundToInt() - 1,
            colors = SliderDefaults.colors(
                thumbColor = Accent,
                activeTrackColor = Accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier
                .weight(1f)
                .semantics {
                    contentDescription = speedDescription
                    stateDescription = label
                },
        )
        IconButton(onClick = { pick(current + SPEED_STEP) }, enabled = current < SPEED_MAX - 0.001f) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.player_speed_faster), tint = TextPrimary)
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Speeds.forEach { speed ->
            GrokChoiceChip(
                label = formatSpeed(speed),
                selected = abs(speed - current) < 0.01f,
                onClick = { pick(speed) },
            )
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { pick(1f) }, enabled = abs(current - 1f) > 0.01f) {
            Text(text = stringResource(R.string.player_speed_reset), color = AccentSoft)
        }
    }
}

internal fun snapSpeed(value: Float): Float {
    val snapped = (value / SPEED_STEP).roundToInt() * SPEED_STEP
    return ((snapped * 100f).roundToInt() / 100f).coerceIn(SPEED_MIN, SPEED_MAX)
}

@Composable
internal fun AspectSheet(current: AspectMode, onPick: (AspectMode) -> Unit) {
    AspectMode.entries.forEach { mode ->
        SelectRow(text = stringResource(aspectLabelId(mode)), selected = mode == current) { onPick(mode) }
    }
}

@Composable
internal fun InterpolationSheet(current: InterpolationMode, onPick: (InterpolationMode) -> Unit) {
    val choices = listOf(
        Triple(InterpolationMode.OFF, R.string.player_interp_off, R.string.player_interp_off_hint),
        Triple(InterpolationMode.BLEND, R.string.player_interp_blend, R.string.player_interp_blend_hint),
        Triple(InterpolationMode.MOTION, R.string.player_interp_motion, R.string.player_interp_motion_hint),
    )
    choices.forEach { (mode, title, hint) ->
        SelectRow(
            text = stringResource(title),
            supporting = stringResource(hint),
            selected = mode == current,
        ) { onPick(mode) }
    }
}

@Composable
internal fun TracksSheet(
    engine: PlayerEngine,
    generation: Int,
    onPickSubtitle: () -> Unit,
    onOpenSubtitleStyle: () -> Unit,
    subtitleDelayMs: Long,
    onSubtitleDelay: (Long) -> Unit,
) {
    val audio = remember(generation, engine) { engine.tracks(C.TRACK_TYPE_AUDIO) }
    val text = remember(generation, engine) { engine.tracks(C.TRACK_TYPE_TEXT) }
    SectionLabel(stringResource(R.string.player_audio))
    if (audio.isEmpty()) {
        Text(
            text = stringResource(R.string.player_no_tracks),
            color = TextMuted,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(vertical = Space.s),
        )
    } else {
        audio.forEachIndexed { index, track ->
            SelectRow(
                text = trackTitle(track, index),
                supporting = trackLanguage(track),
                selected = track.selected,
            ) { engine.selectTrack(track.groupIndex, track.trackIndex) }
        }
    }
    SectionLabel(stringResource(R.string.player_subtitles))
    SelectRow(text = stringResource(R.string.player_subtitles_off), selected = text.none { it.selected }) {
        engine.disableSubtitles()
    }
    text.forEachIndexed { index, track ->
        SelectRow(
            text = trackTitle(track, index),
            supporting = trackLanguage(track),
            selected = track.selected,
        ) { engine.selectTrack(track.groupIndex, track.trackIndex) }
    }
    SectionLabel(stringResource(R.string.player_subtitle_delay))
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
        GrokChoiceChip("−0.5s", false, { onSubtitleDelay(subtitleDelayMs - 500) }, role = Role.Button)
        GrokChoiceChip(
            label = "+%.1fs".format(subtitleDelayMs / 1000f),
            selected = subtitleDelayMs != 0L,
            onClick = { onSubtitleDelay(0L) },
            role = Role.Button,
        )
        GrokChoiceChip("+0.5s", false, { onSubtitleDelay(subtitleDelayMs + 500) }, role = Role.Button)
    }
    Text(
        text = stringResource(R.string.player_subtitle_delay_hint),
        color = TextMuted,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = Space.xs),
    )
    SelectRow(
        text = stringResource(R.string.player_load_subtitle),
        selected = false,
        leading = Icons.Filled.FileOpen,
        onClick = onPickSubtitle,
    )
    SelectRow(
        text = stringResource(R.string.player_subtitle_style),
        selected = false,
        leading = Icons.Filled.FormatColorText,
        onClick = onOpenSubtitleStyle,
    )
}

@Composable
internal fun SubtitleStyleSheet(prefs: UserPrefs, onUpdate: ((UserPrefs) -> UserPrefs) -> Unit) {
    SectionLabel(stringResource(R.string.settings_subtitle_size))
    SubtitleChoices(
        options = SubtitleScales.map { scale ->
            scale to stringResource(R.string.settings_percent_value, (scale * 100).roundToInt())
        },
        selected = SubtitleScales.minByOrNull { abs(it - prefs.subtitleScale) } ?: 1f,
    ) { scale -> onUpdate { it.copy(subtitleScale = scale) } }
    SectionLabel(stringResource(R.string.settings_subtitle_position))
    SubtitleChoices(
        options = SubtitlePositions.map { (position, label) -> position to stringResource(label) },
        selected = prefs.subtitlePosition.coerceIn(0, 2),
    ) { position -> onUpdate { it.copy(subtitlePosition = position) } }
    SectionLabel(stringResource(R.string.settings_subtitle_text_color))
    SubtitleChoices(
        options = SubtitleTextColors.map { (color, label) -> color to stringResource(label) },
        selected = prefs.subtitleTextColor,
    ) { color -> onUpdate { it.copy(subtitleTextColor = color) } }
    SectionLabel(stringResource(R.string.settings_subtitle_background))
    SubtitleChoices(
        options = SubtitleBackgrounds.map { (color, label) -> color to stringResource(label) },
        selected = prefs.subtitleBackgroundColor,
    ) { color -> onUpdate { it.copy(subtitleBackgroundColor = color) } }
    SectionLabel(stringResource(R.string.settings_subtitle_edge))
    SubtitleChoices(
        options = SubtitleEdges.map { (edge, label) -> edge to stringResource(label) },
        selected = prefs.subtitleEdge,
    ) { edge -> onUpdate { it.copy(subtitleEdge = edge) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> SubtitleChoices(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        options.forEach { (value, label) ->
            GrokChoiceChip(label = label, selected = value == selected, onClick = { onPick(value) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EqualizerSheet(equalizer: com.grokplayer.player.EqualizerUi, engine: PlayerEngine) {
    if (!equalizer.ready) {
        Text(text = stringResource(R.string.player_eq_unavailable), color = TextMuted, style = MaterialTheme.typography.bodyMedium)
        return
    }
    SectionLabel(stringResource(R.string.player_eq_presets))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        equalizer.presets.forEach { preset ->
            GrokChoiceChip(
                label = preset.name,
                selected = preset.index == equalizer.currentPreset,
                onClick = { engine.setEqualizerPreset(preset.index) },
            )
        }
    }
    if (equalizer.bands.isNotEmpty()) {
        SectionLabel(stringResource(R.string.player_eq_bands))
        equalizer.bands.take(6).forEach { band ->
            BandSlider(band) { level -> engine.setEqualizerBand(band.index, level) }
        }
    }
}

@Composable
internal fun BandSlider(band: EqBand, onChange: (Int) -> Unit) {
    if (band.maxLevel <= band.minLevel) return
    val range = band.minLevel.toFloat()..band.maxLevel.toFloat()
    val label = stringResource(R.string.player_band_hz, band.centerHz)
    Text(text = label, color = TextMuted, style = MaterialTheme.typography.labelMedium)
    Slider(
        value = band.level.toFloat().coerceIn(range.start, range.endInclusive),
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = Accent,
            activeTrackColor = Accent,
            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
        ),
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
internal fun SleepSheet(current: Int, onPick: (Int) -> Unit) {
    SelectRow(text = stringResource(R.string.player_sleep_off), selected = current == 0) { onPick(0) }
    SleepChoices.forEach { minutes ->
        SelectRow(
            text = stringResource(R.string.player_sleep_minutes, minutes),
            selected = current == minutes,
        ) { onPick(minutes) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AbSheet(state: com.grokplayer.player.PlayerUiState, engine: PlayerEngine) {
    val unset = stringResource(R.string.player_ab_unset)
    Text(
        text = stringResource(R.string.player_ab_point_a, state.abA?.let(::formatTime) ?: unset),
        color = TextPrimary,
        style = MaterialTheme.typography.bodyLarge,
    )
    Text(
        text = stringResource(R.string.player_ab_point_b, state.abB?.let(::formatTime) ?: unset),
        color = TextPrimary,
        style = MaterialTheme.typography.bodyLarge,
    )
    val a = state.abA
    val b = state.abB
    if (a != null && b != null && b <= a) {
        Text(
            text = stringResource(R.string.player_ab_invalid),
            color = Danger,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = Space.xs),
        )
    }
    Spacer(modifier = Modifier.height(Space.s))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        GrokChoiceChip(stringResource(R.string.player_ab_set_a), false, { engine.markAb(pointB = false) }, role = Role.Button)
        GrokChoiceChip(stringResource(R.string.player_ab_set_b), false, { engine.markAb(pointB = true) }, role = Role.Button)
        GrokChoiceChip(stringResource(R.string.player_ab_clear), false, { engine.clearAb() }, role = Role.Button)
    }
}

@Composable
internal fun QueueSheet(items: List<VideoItem>, currentIndex: Int, onPick: (Int) -> Unit) {
    if (items.isEmpty()) {
        Text(
            text = stringResource(R.string.player_queue_empty),
            color = TextMuted,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(vertical = Space.s),
        )
        return
    }
    items.forEachIndexed { index, item ->
        SelectRow(
            text = displayTitle(item.displayName),
            supporting = formatTime(item.durationMs),
            selected = index == currentIndex,
        ) { onPick(index) }
    }
}

/** Icon grid (4 columns) with each tool's current state under its label. */
@Composable
internal fun MoreSheet(state: MoreState, actions: MoreActions) {
    val on = stringResource(R.string.player_state_on)
    val off = stringResource(R.string.player_state_off)
    val decoderLabel = stringResource(
        when (state.decoder) {
            DecoderPreference.AUTO -> R.string.settings_decoder_auto
            DecoderPreference.HARDWARE -> R.string.settings_decoder_hardware
            DecoderPreference.SOFTWARE -> R.string.settings_decoder_software
        },
    )
    val tiles = buildList {
        add(MoreTile(Icons.Filled.Info, stringResource(R.string.player_show_info), if (state.showInfo) on else off, state.showInfo, actions.onToggleInfo))
        add(MoreTile(Icons.Filled.BarChart, stringResource(R.string.player_equalizer), null, false) { actions.onOpen(PlayerSheet.Equalizer) })
        add(
            MoreTile(
                Icons.Filled.Bedtime,
                stringResource(R.string.player_sleep),
                if (state.sleepMinutes > 0) stringResource(R.string.player_sleep_minutes, state.sleepMinutes) else off,
                state.sleepMinutes > 0,
            ) { actions.onOpen(PlayerSheet.Sleep) },
        )
        add(
            MoreTile(
                Icons.Filled.SwapHoriz,
                stringResource(R.string.player_ab),
                state.abA?.let { stringResource(R.string.player_ab_point_a, formatTime(it)) } ?: off,
                state.abA != null,
            ) { actions.onOpen(PlayerSheet.Ab) },
        )
        add(
            MoreTile(
                if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                stringResource(R.string.player_repeat),
                stringResource(
                    when (state.repeatMode) {
                        Player.REPEAT_MODE_ONE -> R.string.player_repeat_state_one
                        Player.REPEAT_MODE_ALL -> R.string.player_repeat_state_all
                        else -> R.string.player_state_off
                    },
                ),
                state.repeatMode != Player.REPEAT_MODE_OFF,
                actions.onCycleRepeat,
            ),
        )
        add(
            MoreTile(
                Icons.Filled.ScreenRotation,
                stringResource(R.string.player_orientation),
                stringResource(orientationLabelId(state.orientation)),
                state.orientation != OrientationLock.SENSOR,
                actions.onCycleOrientation,
            ),
        )
        add(
            MoreTile(
                Icons.Filled.Memory,
                stringResource(R.string.player_decoder),
                decoderLabel,
                state.decoder != DecoderPreference.AUTO,
                actions.onCycleDecoder,
            ),
        )
        add(
            MoreTile(
                Icons.Filled.Headphones,
                stringResource(R.string.player_background),
                if (state.backgroundPlay) on else off,
                state.backgroundPlay,
                actions.onToggleBackground,
            ),
        )
        add(MoreTile(Icons.Filled.PlaylistPlay, stringResource(R.string.player_queue), null, false) { actions.onOpen(PlayerSheet.Queue) })
        add(MoreTile(Icons.Filled.CameraAlt, stringResource(R.string.player_screenshot), null, false, actions.onScreenshot))
        if (state.canPip) {
            add(MoreTile(Icons.Filled.PictureInPictureAlt, stringResource(R.string.player_pip), null, false, actions.onPip))
        }
        add(MoreTile(Icons.Filled.TouchApp, stringResource(R.string.player_guide_open), null, false, actions.onShowGuide))
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        tiles.chunked(4).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { tile -> MoreTileView(tile, Modifier.weight(1f)) }
                repeat(4 - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

private class MoreTile(
    val icon: ImageVector,
    val label: String,
    val state: String?,
    val active: Boolean,
    val onClick: () -> Unit,
)

@Composable
private fun MoreTileView(tile: MoreTile, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(GrokShapes.card)
            .clickable(role = Role.Button, onClick = tile.onClick)
            .semantics(mergeDescendants = true) {
                tile.state?.let { stateDescription = it }
            }
            .padding(vertical = Space.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (tile.active) AccentTint else Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(tile.icon, contentDescription = null, tint = if (tile.active) AccentSoft else TextPrimary)
        }
        Text(
            text = tile.label,
            color = TextPrimary,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Space.xs, start = Space.xs, end = Space.xs),
        )
        Text(
            text = tile.state ?: " ",
            color = AccentSoft,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

@Composable
internal fun SelectRow(
    text: String,
    selected: Boolean,
    supporting: String? = null,
    leading: ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(GrokShapes.card)
            .background(if (selected) AccentTint else Color.Transparent)
            .then(
                if (leading == null) {
                    Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                } else {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                },
            )
            .padding(horizontal = Space.m, vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = TextMuted)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                color = if (selected) AccentSoft else TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (supporting != null) {
                Text(text = supporting, color = TextMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = AccentSoft, modifier = Modifier.size(MinTouch / 2))
        }
    }
}

/** "Track 1 · Stereo · AAC" — the name wins over the index when the file carries one. */
@Composable
internal fun trackTitle(track: PlayerTrack, index: Int): String {
    val name = track.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.player_track_index, index + 1)
    val details = buildList {
        channelLabelId(track.channelCount)?.let { add(stringResource(it)) }
            ?: track.channelCount.takeIf { it > 2 }?.let { add(stringResource(R.string.player_track_channels, it)) }
        codecLabel(track.mimeType)?.let { add(it) }
    }
    return (listOf(name) + details).joinToString(" · ")
}

/** Language name in the user's locale, or "Unknown language" for missing / "und" tags. */
@Composable
internal fun trackLanguage(track: PlayerTrack): String {
    val tag = track.language?.trim().orEmpty()
    if (tag.isEmpty() || tag.equals("und", ignoreCase = true)) return stringResource(R.string.player_track_lang_unknown)
    val name = Locale.forLanguageTag(tag).getDisplayLanguage(Locale.getDefault())
    return name.takeIf { it.isNotBlank() && !it.equals(tag, ignoreCase = true) }
        ?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
        ?: tag
}

internal fun channelLabelId(channels: Int): Int? = when (channels) {
    1 -> R.string.player_track_mono
    2 -> R.string.player_track_stereo
    6 -> R.string.player_track_51
    8 -> R.string.player_track_71
    else -> null
}

/** Human codec name for a media3 MIME type; null when unknown or not worth showing. */
internal fun codecLabel(mime: String?): String? {
    val value = mime?.lowercase(Locale.ROOT)?.trim() ?: return null
    return when (value) {
        "audio/mp4a-latm" -> "AAC"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        "audio/eac3-joc" -> "Dolby Atmos"
        "audio/ac4" -> "AC-4"
        "audio/opus" -> "Opus"
        "audio/mpeg" -> "MP3"
        "audio/flac" -> "FLAC"
        "audio/vorbis" -> "Vorbis"
        "audio/alac" -> "ALAC"
        "audio/vnd.dts" -> "DTS"
        "audio/vnd.dts.hd" -> "DTS-HD"
        "audio/true-hd" -> "TrueHD"
        "audio/raw" -> "PCM"
        "application/x-subrip" -> "SRT"
        "text/x-ssa" -> "SSA/ASS"
        "text/vtt" -> "WebVTT"
        "application/ttml+xml" -> "TTML"
        "application/pgs" -> "PGS"
        "application/vobsub" -> "VobSub"
        "application/dvbsubs" -> "DVB"
        "application/cea-608" -> "CEA-608"
        "application/cea-708" -> "CEA-708"
        "application/x-media3-cues" -> null
        else -> value.substringAfter('/').takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT)
    }
}

@Composable
internal fun interpolationLabel(mode: InterpolationMode): String = stringResource(interpolationLabelId(mode))

internal fun interpolationLabelId(mode: InterpolationMode): Int = when (mode) {
    InterpolationMode.OFF -> R.string.player_interp_off
    InterpolationMode.BLEND -> R.string.player_interp_blend
    InterpolationMode.MOTION -> R.string.player_interp_motion
}

internal fun aspectLabelId(mode: AspectMode): Int = when (mode) {
    AspectMode.FIT -> R.string.player_aspect_fit
    AspectMode.CROP -> R.string.player_aspect_crop
    AspectMode.STRETCH -> R.string.player_aspect_stretch
    AspectMode.RATIO_16_9 -> R.string.player_aspect_16_9
    AspectMode.RATIO_4_3 -> R.string.player_aspect_4_3
}

internal fun orientationLabelId(lock: OrientationLock): Int = when (lock) {
    OrientationLock.SENSOR -> R.string.player_orientation_auto
    OrientationLock.LANDSCAPE -> R.string.player_orientation_landscape
    OrientationLock.PORTRAIT -> R.string.player_orientation_portrait
    OrientationLock.VIDEO -> R.string.settings_orientation_video
}

@Composable
internal fun fpsText(value: Float): String {
    return if (value <= 0.05f) {
        stringResource(R.string.player_hud_none)
    } else {
        stringResource(R.string.player_hud_fps, value)
    }
}

internal fun sheetTitle(sheet: PlayerSheet): Int = when (sheet) {
    PlayerSheet.Speed -> R.string.player_sheet_speed
    PlayerSheet.Aspect -> R.string.player_sheet_aspect
    PlayerSheet.Interpolation -> R.string.player_sheet_interpolation
    PlayerSheet.Tracks -> R.string.player_sheet_tracks
    PlayerSheet.Equalizer -> R.string.player_sheet_equalizer
    PlayerSheet.Sleep -> R.string.player_sheet_sleep
    PlayerSheet.Ab -> R.string.player_sheet_ab
    PlayerSheet.SubtitleStyle -> R.string.player_sheet_subtitle_style
    PlayerSheet.Queue -> R.string.player_sheet_queue
    PlayerSheet.More, PlayerSheet.None -> R.string.player_more
}
