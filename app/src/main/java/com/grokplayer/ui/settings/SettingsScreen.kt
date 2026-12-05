package com.grokplayer.ui.settings

import androidx.compose.foundation.layout.FlowRow
import com.grokplayer.ui.theme.GrokShapes
import com.grokplayer.ui.theme.Space
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokplayer.R
import com.grokplayer.data.UserPreferences
import com.grokplayer.domain.DecoderPreference
import com.grokplayer.domain.InterpolationMode
import com.grokplayer.domain.OrientationLock
import com.grokplayer.domain.UserPrefs
import com.grokplayer.ui.LocalUserPreferences
import com.grokplayer.ui.SubtitleBackgrounds
import com.grokplayer.ui.SubtitleEdges
import com.grokplayer.ui.SubtitlePositions
import com.grokplayer.ui.SubtitleScales
import com.grokplayer.ui.SubtitleTextColors
import com.grokplayer.ui.components.GrokChoiceChip
import com.grokplayer.ui.theme.Accent
import com.grokplayer.ui.theme.DynamicColorSupported
import com.grokplayer.ui.library.rememberShowHiddenToggle
import com.grokplayer.ui.theme.Ink
import com.grokplayer.ui.theme.SurfaceHigh
import com.grokplayer.ui.theme.SurfaceInk
import com.grokplayer.ui.theme.TextMuted
import com.grokplayer.ui.theme.TextPrimary
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val CardHairline = TextMuted.copy(alpha = 0.16f)

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val preferences = LocalUserPreferences.current
    val prefs by preferences.prefs.collectAsState(initial = UserPrefs())
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        SettingsTopBar(onBack)
        HorizontalDivider(thickness = 1.dp, color = SurfaceHigh)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Unfolded / tablet widths: keep rows readable instead of stretching edge to edge.
            Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                PlaybackSection(prefs, preferences, scope)
                GesturesSection(prefs, preferences, scope)
                SubtitleSection(prefs, preferences, scope)
                DisplaySection(prefs, preferences, scope)
                LibrarySection(prefs, preferences, scope)
                AboutSection()
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SubtitleSection(
    prefs: UserPrefs,
    preferences: UserPreferences,
    scope: CoroutineScope,
) {
    SettingsSection(title = stringResource(R.string.settings_section_subtitles)) {
        OptionGroup(
            title = stringResource(R.string.settings_subtitle_size),
            subtitle = null,
            options = SubtitleScales.map { scale ->
                scale to stringResource(R.string.settings_percent_value, (scale * 100).roundToInt())
            },
            selected = SubtitleScales.minByOrNull { abs(it - prefs.subtitleScale) } ?: 1f,
            onSelect = { scale ->
                scope.launch { preferences.update { it.copy(subtitleScale = scale) } }
            },
        )
        SettingsDivider()
        OptionGroup(
            title = stringResource(R.string.settings_subtitle_position),
            subtitle = null,
            options = SubtitlePositions.map { (position, label) -> position to stringResource(label) },
            selected = prefs.subtitlePosition.coerceIn(0, 2),
            onSelect = { position ->
                scope.launch { preferences.update { it.copy(subtitlePosition = position) } }
            },
        )
        SettingsDivider()
        val textColors = SubtitleTextColors.map { (color, label) -> color to stringResource(label) }
        OptionGroup(
            title = stringResource(R.string.settings_subtitle_text_color),
            subtitle = null,
            options = textColors,
            selected = textColors.firstOrNull { it.first == prefs.subtitleTextColor }?.first ?: textColors.first().first,
            onSelect = { color ->
                scope.launch { preferences.update { it.copy(subtitleTextColor = color) } }
            },
        )
        SettingsDivider()
        val backgrounds = SubtitleBackgrounds.map { (color, label) -> color to stringResource(label) }
        OptionGroup(
            title = stringResource(R.string.settings_subtitle_background),
            subtitle = null,
            options = backgrounds,
            selected = backgrounds.firstOrNull { it.first == prefs.subtitleBackgroundColor }?.first ?: backgrounds.first().first,
            onSelect = { color ->
                scope.launch { preferences.update { it.copy(subtitleBackgroundColor = color) } }
            },
        )
        SettingsDivider()
        val edges = SubtitleEdges.map { (edge, label) -> edge to stringResource(label) }
        OptionGroup(
            title = stringResource(R.string.settings_subtitle_edge),
            subtitle = null,
            options = edges,
            selected = edges.firstOrNull { it.first == prefs.subtitleEdge }?.first ?: edges.first().first,
            onSelect = { edge ->
                scope.launch { preferences.update { it.copy(subtitleEdge = edge) } }
            },
        )
    }
}

@Composable
private fun SettingsTopBar(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.settings_back),
                tint = TextPrimary,
            )
        }
        Text(
            text = stringResource(R.string.settings_title),
            modifier = Modifier
                .weight(1f)
                .padding(start = Space.xs),
            color = TextPrimary,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlaybackSection(
    prefs: UserPrefs,
    preferences: UserPreferences,
    scope: CoroutineScope,
) {
    val interpolationSubtitle = when (prefs.interpolationMode) {
        InterpolationMode.OFF -> stringResource(R.string.settings_interpolation_subtitle_off)
        InterpolationMode.BLEND -> stringResource(R.string.settings_interpolation_subtitle_blend)
        InterpolationMode.MOTION -> stringResource(R.string.settings_interpolation_subtitle_motion)
    }
    SettingsSection(title = stringResource(R.string.settings_section_playback)) {
        OptionGroup(
            title = stringResource(R.string.settings_interpolation),
            subtitle = interpolationSubtitle,
            options = listOf(
                InterpolationMode.OFF to stringResource(R.string.settings_interpolation_off),
                InterpolationMode.BLEND to stringResource(R.string.settings_interpolation_blend),
                InterpolationMode.MOTION to stringResource(R.string.settings_interpolation_motion),
            ),
            selected = prefs.interpolationMode,
            onSelect = { mode ->
                scope.launch { preferences.update { it.copy(interpolationMode = mode) } }
            },
        )
        SettingsDivider()
        OptionGroup(
            title = stringResource(R.string.settings_target_fps),
            subtitle = null,
            options = listOf(
                0 to stringResource(R.string.settings_fps_display),
                48 to 48.toString(),
                60 to 60.toString(),
                90 to 90.toString(),
                120 to 120.toString(),
            ),
            selected = prefs.targetFps,
            onSelect = { fps ->
                scope.launch { preferences.update { it.copy(targetFps = fps) } }
            },
        )
        SettingsDivider()
        OptionGroup(
            title = stringResource(R.string.settings_decoder),
            subtitle = null,
            options = listOf(
                DecoderPreference.AUTO to stringResource(R.string.settings_decoder_auto),
                DecoderPreference.HARDWARE to stringResource(R.string.settings_decoder_hardware),
                DecoderPreference.SOFTWARE to stringResource(R.string.settings_decoder_software),
            ),
            selected = prefs.decoder,
            onSelect = { decoder ->
                scope.launch { preferences.update { it.copy(decoder = decoder) } }
            },
        )
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.settings_reduce_player_motion),
            summary = stringResource(R.string.settings_reduce_player_motion_summary),
            checked = prefs.reducePlayerMotion,
            onCheckedChange = { checked -> scope.launch { preferences.update { it.copy(reducePlayerMotion = checked) } } },
        )
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.settings_protect_titles),
            summary = stringResource(R.string.settings_protect_titles_summary),
            checked = prefs.protectMediaTitles,
            onCheckedChange = { checked -> scope.launch { preferences.update { it.copy(protectMediaTitles = checked) } } },
        )
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.settings_pin_controls),
            summary = stringResource(R.string.settings_pin_controls_summary),
            checked = prefs.keepControlsVisible,
            onCheckedChange = { checked -> scope.launch { preferences.update { it.copy(keepControlsVisible = checked) } } },
        )
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.settings_resume),
            summary = stringResource(R.string.settings_resume_summary),
            checked = prefs.resumeEnabled,
            onCheckedChange = { checked ->
                scope.launch { preferences.update { it.copy(resumeEnabled = checked) } }
            },
        )
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.settings_background_play),
            summary = stringResource(R.string.settings_background_play_summary),
            checked = prefs.backgroundPlay,
            onCheckedChange = { checked ->
                scope.launch { preferences.update { it.copy(backgroundPlay = checked) } }
            },
        )
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.settings_auto_pip),
            summary = stringResource(R.string.settings_auto_pip_summary),
            checked = prefs.autoPip,
            onCheckedChange = { checked ->
                scope.launch { preferences.update { it.copy(autoPip = checked) } }
            },
        )
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.settings_show_hud),
            summary = stringResource(R.string.settings_show_hud_summary),
            checked = prefs.showHud,
            onCheckedChange = { checked ->
                scope.launch { preferences.update { it.copy(showHud = checked) } }
            },
        )
    }
}

@Composable
private fun GesturesSection(
    prefs: UserPrefs,
    preferences: UserPreferences,
    scope: CoroutineScope,
) {
    SettingsSection(title = stringResource(R.string.settings_section_gestures)) {
        SliderRow(
            title = stringResource(R.string.settings_double_tap_seek),
            value = prefs.doubleTapSeekSec.coerceIn(5, 30).toFloat(),
            range = 5f..30f,
            step = 5f,
            format = { seconds ->
                stringResource(R.string.settings_seconds_value, seconds.roundToInt())
            },
            onCommit = { seconds ->
                scope.launch {
                    preferences.update { it.copy(doubleTapSeekSec = seconds.roundToInt()) }
                }
            },
        )
        SettingsDivider()
        SliderRow(
            title = stringResource(R.string.settings_long_press_speed),
            value = prefs.longPressSpeed.coerceIn(1.5f, 4f),
            range = 1.5f..4f,
            step = 0.5f,
            format = { speed ->
                stringResource(R.string.settings_speed_value, speed)
            },
            onCommit = { speed ->
                scope.launch { preferences.update { it.copy(longPressSpeed = speed) } }
            },
        )
    }
}

@Composable
private fun DisplaySection(
    prefs: UserPrefs,
    preferences: UserPreferences,
    scope: CoroutineScope,
) {
    SettingsSection(title = stringResource(R.string.settings_section_display)) {
        OptionGroup(
            title = stringResource(R.string.settings_orientation),
            subtitle = stringResource(R.string.settings_orientation_subtitle),
            options = listOf(
                OrientationLock.SENSOR to stringResource(R.string.settings_orientation_sensor),
                OrientationLock.LANDSCAPE to stringResource(R.string.settings_orientation_landscape),
                OrientationLock.PORTRAIT to stringResource(R.string.settings_orientation_portrait),
                OrientationLock.VIDEO to stringResource(R.string.settings_orientation_video),
            ),
            selected = prefs.orientation,
            onSelect = { orientation ->
                scope.launch { preferences.update { it.copy(orientation = orientation) } }
            },
        )
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.settings_remember_brightness),
            summary = stringResource(R.string.settings_remember_brightness_summary),
            checked = prefs.rememberBrightness,
            onCheckedChange = { checked ->
                scope.launch { preferences.update { it.copy(rememberBrightness = checked) } }
            },
        )
        if (DynamicColorSupported) {
            SettingsDivider()
            SwitchRow(
                title = stringResource(R.string.settings_dynamic_color),
                summary = stringResource(R.string.settings_dynamic_color_summary),
                checked = prefs.dynamicColor,
                onCheckedChange = { checked ->
                    scope.launch { preferences.update { it.copy(dynamicColor = checked) } }
                },
            )
        }
    }
}

@Composable
private fun LibrarySection(
    prefs: UserPrefs,
    preferences: UserPreferences,
    scope: CoroutineScope,
) {
    val toggleHidden = rememberShowHiddenToggle(prefs.showHidden) { on ->
        scope.launch { preferences.update { it.copy(showHidden = on) } }
    }
    SettingsSection(title = stringResource(R.string.settings_section_library)) {
        SwitchRow(
            title = stringResource(R.string.lib_show_hidden),
            summary = stringResource(R.string.settings_show_hidden_summary),
            checked = prefs.showHidden,
            onCheckedChange = { toggleHidden() },
        )
    }
}

@Composable
private fun AboutSection() {
    SettingsSection(title = stringResource(R.string.settings_section_about)) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)) {
            Text(
                text = stringResource(R.string.settings_about_app_name),
                color = TextPrimary,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            val context = LocalContext.current
            val version = remember(context) {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
            }
            if (!version.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.settings_about_version, version),
                    color = TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AboutParagraph(stringResource(R.string.settings_about_body_local))
                AboutParagraph(stringResource(R.string.settings_about_body_motion))
                AboutParagraph(stringResource(R.string.settings_about_body_fallback))
            }
        }
    }
}

@Composable
private fun AboutParagraph(text: String) {
    Text(
        text = text,
        color = TextMuted,
        style = MaterialTheme.typography.bodyMedium,
        lineHeight = 22.sp,
    )
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(
            text = title,
            modifier = Modifier
                .padding(start = 32.dp, end = 32.dp, top = 4.dp, bottom = 8.dp)
                .semantics { heading() },
            color = TextMuted,
            style = MaterialTheme.typography.labelMedium,
        )
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(GrokShapes.card)
                .background(SurfaceInk),
            content = content,
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = CardHairline,
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> OptionGroup(
    title: String,
    subtitle: String?,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = title,
            color = TextPrimary,
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(Space.xs))
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            options.forEach { (value, label) ->
                GrokChoiceChip(
                    label = label,
                    selected = value == selected,
                    onClick = { onSelect(value) },
                )
            }
        }
        if (subtitle != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = title,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = summary,
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.clearAndSetSemantics {},
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = Accent,
                checkedBorderColor = Accent,
                uncheckedThumbColor = TextMuted,
                uncheckedTrackColor = SurfaceHigh,
                uncheckedBorderColor = TextMuted.copy(alpha = 0.4f),
            ),
        )
    }
}

@Composable
private fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    format: @Composable (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    // Hold the drag position until DataStore emits the same value.
    // A plain array so the release callback sees the latest snap in this gesture.
    val drag = remember { floatArrayOf(Float.NaN) }
    var pending by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(value) {
        val held = pending
        if (held != null && abs(held - value) < 0.01f) {
            pending = null
            drag[0] = Float.NaN
        }
    }
    val shown = snapToStep(pending ?: value, range.start, range.endInclusive, step)
    val currentLabel = format(shown)
    val startLabel = format(range.start)
    val endLabel = format(range.endInclusive)
    // Slider steps are the stops between the endpoints.
    val stopsBetween = ((range.endInclusive - range.start) / step).roundToInt() - 1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                color = TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = currentLabel,
                color = Accent,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(
            value = shown,
            onValueChange = { raw ->
                val snapped = snapToStep(raw, range.start, range.endInclusive, step)
                drag[0] = snapped
                pending = snapped
            },
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = title
                    stateDescription = currentLabel
                },
            valueRange = range,
            steps = stopsBetween.coerceAtLeast(0),
            onValueChangeFinished = {
                val next = drag[0]
                if (next.isNaN() || abs(next - value) < 0.01f) {
                    pending = null
                    drag[0] = Float.NaN
                } else {
                    onCommit(next)
                }
            },
            colors = SliderDefaults.colors(
                thumbColor = TextPrimary,
                activeTrackColor = Accent,
                activeTickColor = Accent,
                inactiveTrackColor = TextMuted.copy(alpha = 0.28f),
                inactiveTickColor = TextMuted.copy(alpha = 0.28f),
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = startLabel,
                color = TextMuted,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                text = endLabel,
                color = TextMuted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

private fun snapToStep(value: Float, min: Float, max: Float, step: Float): Float {
    if (step <= 0f) return value.coerceIn(min, max)
    val index = ((value - min) / step).roundToInt()
    return (min + index * step).coerceIn(min, max)
}

