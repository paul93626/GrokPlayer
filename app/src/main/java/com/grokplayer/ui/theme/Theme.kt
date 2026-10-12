package com.grokplayer.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Code-editor dark: neutral blacks, soft white text, one calm green accent (no neon).
val Ink = Color(0xFF0B0C0C)
val SurfaceInk = Color(0xFF161817)
val SurfaceHigh = Color(0xFF222523)
val TextPrimary = Color(0xFFE6E8E6)
val TextMuted = Color(0xFF959B97)
val Danger = Color(0xFFE06C75)
val Good = Color(0xFF6DBE8C)

private val BrandAccent = Color(0xFF4FA477)
private val BrandOnAccent = Color(0xFF07140D)
private val BrandAccentWarm = Color(0xFFD2A85E)
private val BrandOnAccentWarm = Color(0xFF231A08)

/**
 * Accent colors are snapshot state so the Material You option recolors every
 * screen (including plain Box/Canvas drawing that reads [Accent] directly)
 * without threading the scheme through each call site. Surfaces stay the
 * fixed dark cinema palette either way.
 */
private object AccentPalette {
    var accent by mutableStateOf(BrandAccent)
    var onAccent by mutableStateOf(BrandOnAccent)
    var accentWarm by mutableStateOf(BrandAccentWarm)
    var onAccentWarm by mutableStateOf(BrandOnAccentWarm)
}

val Accent: Color get() = AccentPalette.accent
val OnAccent: Color get() = AccentPalette.onAccent
val AccentWarm: Color get() = AccentPalette.accentWarm
val OnAccentWarm: Color get() = AccentPalette.onAccentWarm

private fun grokScheme(
    accent: Color,
    onAccent: Color,
    warm: Color,
    onWarm: Color,
) = darkColorScheme(
    primary = accent,
    onPrimary = onAccent,
    secondary = warm,
    onSecondary = onWarm,
    background = Ink,
    onBackground = TextPrimary,
    surface = SurfaceInk,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = TextMuted,
    error = Danger,
    onError = Color.White,
)

/** True on Android 12+, where wallpaper-based colors exist. */
val DynamicColorSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun GrokPlayerTheme(
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val useDynamic = dynamicColor && DynamicColorSupported
    val scheme = remember(useDynamic, context) {
        if (useDynamic) {
            val wall = dynamicDarkColorScheme(context)
            grokScheme(wall.primary, wall.onPrimary, wall.tertiary, wall.onTertiary)
        } else {
            grokScheme(BrandAccent, BrandOnAccent, BrandAccentWarm, BrandOnAccentWarm)
        }
    }
    SideEffect {
        AccentPalette.accent = scheme.primary
        AccentPalette.onAccent = scheme.onPrimary
        AccentPalette.accentWarm = scheme.secondary
        AccentPalette.onAccentWarm = scheme.onSecondary
    }
    MaterialTheme(
        colorScheme = scheme,
        content = content,
    )
}
