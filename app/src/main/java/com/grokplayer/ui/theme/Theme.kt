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

val Ink = Color(0xFF05060A)
val SurfaceInk = Color(0xFF14161F)
val SurfaceHigh = Color(0xFF1E2230)
val TextPrimary = Color(0xFFF4F6FB)
val TextMuted = Color(0xFF9AA3B5)
val Danger = Color(0xFFFF5D73)
val Good = Color(0xFF3DDC97)

private val BrandAccent = Color(0xFF7C6CFF)
private val BrandOnAccent = Color(0xFF140F2E)
private val BrandAccentWarm = Color(0xFFFFB45A)
private val BrandOnAccentWarm = Color(0xFF2A1C08)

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
