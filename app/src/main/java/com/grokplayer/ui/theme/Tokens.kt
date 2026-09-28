package com.grokplayer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * Design tokens (design-review/mockups.html §6). Screens use these instead of literals:
 * spacing on a 4dp grid, six corner radii, two overlay alphas, one motion scale.
 * Type comes from MaterialTheme.typography only (titleLarge 22 · titleMedium 16 ·
 * titleSmall 14 · bodyMedium 14 · labelLarge 14 · labelMedium 12 · labelSmall 11).
 */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object Radius {
    val badge = 4.dp
    val thumb = 8.dp
    val chip = 8.dp
    val card = 12.dp
    val panel = 16.dp
    val sheet = 28.dp
}

object GrokShapes {
    val badge = RoundedCornerShape(Radius.badge)
    val thumb = RoundedCornerShape(Radius.thumb)
    val chip = RoundedCornerShape(Radius.chip)
    val card = RoundedCornerShape(Radius.card)
    val panel = RoundedCornerShape(Radius.panel)
    val sheetTop = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)
}

/** Colors for chrome drawn over video: white content, black scrims, accent only for progress/selection. */
object OnVideo {
    val content = Color.White
    val contentMuted = Color.White.copy(alpha = 0.70f)
    val scrim = Color.Black.copy(alpha = 0.60f)
    val pill = Color.Black.copy(alpha = 0.55f)
    val subtle = Color.White.copy(alpha = 0.12f)
    val playButton = Color.White.copy(alpha = 0.16f)
    val track = Color.White.copy(alpha = 0.24f)
    val buffered = Color.White.copy(alpha = 0.46f)
    val badge = Color.Black.copy(alpha = 0.62f)
}

object Motion {
    const val ENTER_MS = 150
    const val EXIT_MS = 120
    const val PANEL_MS = 250
}

/** Minimum touch target for anything tappable. */
val MinTouch = 48.dp

/** Text/icon color on an accent-tinted surface (selected chip, non-default state pill). */
val AccentSoft: Color get() = lerp(Accent, Color.White, 0.72f)

/** Accent tint behind selected items. */
val AccentTint: Color get() = Accent.copy(alpha = 0.26f)

/** Hairline borders and dividers on the dark surfaces. */
val Hairline = Color.White.copy(alpha = 0.10f)
