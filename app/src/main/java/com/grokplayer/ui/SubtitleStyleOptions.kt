package com.grokplayer.ui

import com.grokplayer.R

internal val SubtitleScales = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

internal val SubtitlePositions = listOf(
    0 to R.string.settings_subtitle_position_low,
    1 to R.string.settings_subtitle_position_mid,
    2 to R.string.settings_subtitle_position_high,
)

internal val SubtitleTextColors = listOf(
    0xFFFFFFFF.toInt() to R.string.settings_subtitle_color_white,
    0xFFFFEB3B.toInt() to R.string.settings_subtitle_color_yellow,
    0xFF4DD0E1.toInt() to R.string.settings_subtitle_color_cyan,
    0xFF81C784.toInt() to R.string.settings_subtitle_color_green,
)

internal val SubtitleBackgrounds = listOf(
    0x00000000 to R.string.settings_subtitle_bg_none,
    0xB3000000.toInt() to R.string.settings_subtitle_bg_translucent,
    0xFF000000.toInt() to R.string.settings_subtitle_bg_black,
)

internal val SubtitleEdges = listOf(
    0 to R.string.settings_subtitle_edge_none,
    1 to R.string.settings_subtitle_edge_outline,
    2 to R.string.settings_subtitle_edge_shadow,
)
