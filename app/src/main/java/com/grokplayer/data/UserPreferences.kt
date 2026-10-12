package com.grokplayer.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.grokplayer.domain.DecoderPreference
import com.grokplayer.domain.InterpolationMode
import com.grokplayer.domain.OrientationLock
import com.grokplayer.domain.UserPrefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.userPrefsStore by preferencesDataStore(name = "user_prefs")

interface UserPreferences {
    val prefs: Flow<UserPrefs>
    suspend fun update(transform: (UserPrefs) -> UserPrefs)
    suspend fun current(): UserPrefs
}

fun createUserPreferences(context: Context): UserPreferences =
    DataStoreUserPreferences(context.applicationContext)

private class DataStoreUserPreferences(
    context: Context,
) : UserPreferences {
    private val store = context.userPrefsStore

    override val prefs: Flow<UserPrefs> = store.data.map { it.toUserPrefs() }

    override suspend fun current(): UserPrefs = prefs.first()

    override suspend fun update(transform: (UserPrefs) -> UserPrefs) {
        store.edit { prefs ->
            val next = transform(prefs.toUserPrefs())
            prefs[Keys.INTERP] = next.interpolationMode.name
            prefs[Keys.TARGET_FPS] = next.targetFps
            prefs[Keys.DECODER] = next.decoder.name
            prefs[Keys.RESUME] = next.resumeEnabled
            prefs[Keys.PROTECT_TITLES] = next.protectMediaTitles
            prefs[Keys.PIN_CONTROLS] = next.keepControlsVisible
            prefs[Keys.REDUCE_PLAYER_MOTION] = next.reducePlayerMotion
            prefs[Keys.BACKGROUND] = next.backgroundPlay
            prefs[Keys.SEEK_SEC] = next.doubleTapSeekSec.coerceIn(5, 60)
            prefs[Keys.LONG_PRESS] = next.longPressSpeed.coerceIn(1.25f, 4f)
            prefs[Keys.REMEMBER_BRIGHTNESS] = next.rememberBrightness
            prefs[Keys.BRIGHTNESS] = next.brightness.coerceIn(-1f, 1f)
            prefs[Keys.HUD] = next.showHud
            prefs[Keys.ORIENTATION] = next.orientation.name
            prefs[Keys.PIP] = next.autoPip
            prefs[Keys.GESTURE_GUIDE] = next.gestureGuideSeen
            prefs[Keys.SUB_SCALE] = next.subtitleScale.coerceIn(0.5f, 2.5f)
            prefs[Keys.SUB_TEXT_COLOR] = next.subtitleTextColor
            prefs[Keys.SUB_BG_COLOR] = next.subtitleBackgroundColor
            prefs[Keys.SUB_EDGE] = next.subtitleEdge.coerceIn(0, 2)
            prefs[Keys.SUB_POSITION] = next.subtitlePosition.coerceIn(0, 2)
            prefs[Keys.DYNAMIC_COLOR] = next.dynamicColor
            prefs[Keys.SHOW_HIDDEN] = next.showHidden
        }
    }
}

private object Keys {
    val INTERP = stringPreferencesKey("interp_mode")
    val TARGET_FPS = intPreferencesKey("target_fps")
    val DECODER = stringPreferencesKey("decoder")
    val RESUME = booleanPreferencesKey("resume")
    val PROTECT_TITLES = booleanPreferencesKey("protect_media_titles")
    val PIN_CONTROLS = booleanPreferencesKey("pin_controls")
    val REDUCE_PLAYER_MOTION = booleanPreferencesKey("reduce_player_motion")
    val BACKGROUND = booleanPreferencesKey("background")
    val SEEK_SEC = intPreferencesKey("seek_sec")
    val LONG_PRESS = floatPreferencesKey("long_press_speed")
    val REMEMBER_BRIGHTNESS = booleanPreferencesKey("remember_brightness")
    val BRIGHTNESS = floatPreferencesKey("brightness")
    val HUD = booleanPreferencesKey("show_hud")
    val ORIENTATION = stringPreferencesKey("orientation")
    val PIP = booleanPreferencesKey("auto_pip")
    val GESTURE_GUIDE = booleanPreferencesKey("gesture_guide_seen")
    val SUB_SCALE = floatPreferencesKey("subtitle_scale")
    val SUB_TEXT_COLOR = intPreferencesKey("subtitle_text_color")
    val SUB_BG_COLOR = intPreferencesKey("subtitle_bg_color")
    val SUB_EDGE = intPreferencesKey("subtitle_edge")
    // Legacy boolean; read-only, used to migrate users who turned the subtitle box on.
    val SUB_BACKGROUND = booleanPreferencesKey("subtitle_background")
    val SUB_POSITION = intPreferencesKey("subtitle_position")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
}

private fun Preferences.toUserPrefs(): UserPrefs = UserPrefs(
    interpolationMode = enumOr(this[Keys.INTERP], InterpolationMode.OFF),
    targetFps = this[Keys.TARGET_FPS] ?: 0,
    decoder = enumOr(this[Keys.DECODER], DecoderPreference.AUTO),
    resumeEnabled = this[Keys.RESUME] ?: true,
    protectMediaTitles = this[Keys.PROTECT_TITLES] ?: true,
    keepControlsVisible = this[Keys.PIN_CONTROLS] ?: false,
    reducePlayerMotion = this[Keys.REDUCE_PLAYER_MOTION] ?: false,
    backgroundPlay = this[Keys.BACKGROUND] ?: false,
    doubleTapSeekSec = this[Keys.SEEK_SEC] ?: 10,
    longPressSpeed = this[Keys.LONG_PRESS] ?: 2f,
    rememberBrightness = this[Keys.REMEMBER_BRIGHTNESS] ?: false,
    brightness = this[Keys.BRIGHTNESS] ?: -1f,
    showHud = this[Keys.HUD] ?: false,
    orientation = enumOr(this[Keys.ORIENTATION], OrientationLock.SENSOR),
    autoPip = this[Keys.PIP] ?: true,
    gestureGuideSeen = this[Keys.GESTURE_GUIDE] ?: false,
    subtitleScale = this[Keys.SUB_SCALE] ?: 1f,
    subtitleTextColor = this[Keys.SUB_TEXT_COLOR] ?: 0xFFFFFFFF.toInt(),
    subtitleBackgroundColor = this[Keys.SUB_BG_COLOR]
        ?: if (this[Keys.SUB_BACKGROUND] == true) 0xB3000000.toInt() else 0x00000000,
    subtitleEdge = this[Keys.SUB_EDGE] ?: 1,
    subtitlePosition = this[Keys.SUB_POSITION] ?: 0,
    dynamicColor = this[Keys.DYNAMIC_COLOR] ?: false,
    showHidden = this[Keys.SHOW_HIDDEN] ?: false,
)

private inline fun <reified T : Enum<T>> enumOr(raw: String?, fallback: T): T {
    if (raw == null) return fallback
    return enumValues<T>().firstOrNull { it.name == raw } ?: fallback
}

