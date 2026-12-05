package com.grokplayer.domain

import android.net.Uri

/**
 * Cross-feature models. Owned by the orchestrator.
 * Feature packages must not rename these types or their fields.
 */

enum class InterpolationMode {
    OFF,
    BLEND,
    MOTION,
}

enum class DecoderPreference {
    AUTO,
    HARDWARE,
    SOFTWARE,
}

enum class OrientationLock {
    SENSOR,
    LANDSCAPE,
    PORTRAIT,
    /** Landscape when the video is wider than tall, portrait otherwise. */
    VIDEO,
}

enum class AspectMode {
    FIT,
    CROP,
    STRETCH,
    RATIO_16_9,
    RATIO_4_3,
}

data class VideoItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val dateAddedEpochSec: Long,
    val bucketId: String,
    val bucketDisplayName: String,
    val mimeType: String,
    val relativePath: String = "",
    val storageVolume: String = "external_primary",
)

data class VideoFolder(
    val bucketId: String,
    val name: String,
    val count: Int,
    val thumbnailUri: Uri?,
)

data class Bookmark(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtEpochMs: Long,
)

data class UserPrefs(
    val interpolationMode: InterpolationMode = InterpolationMode.OFF,
    val targetFps: Int = 0,
    val decoder: DecoderPreference = DecoderPreference.AUTO,
    val resumeEnabled: Boolean = true,
    val protectMediaTitles: Boolean = true,
    val keepControlsVisible: Boolean = false,
    val reducePlayerMotion: Boolean = false,
    val backgroundPlay: Boolean = false,
    val doubleTapSeekSec: Int = 10,
    val longPressSpeed: Float = 2f,
    val rememberBrightness: Boolean = false,
    val brightness: Float = -1f,
    val showHud: Boolean = false,
    val orientation: OrientationLock = OrientationLock.SENSOR,
    val autoPip: Boolean = true,
    val gestureGuideSeen: Boolean = false,
    /** Subtitle text size multiplier on top of the system caption scale. */
    val subtitleScale: Float = 1f,
    /** Subtitle text color (ARGB). */
    val subtitleTextColor: Int = 0xFFFFFFFF.toInt(),
    /** Subtitle background box color (ARGB); transparent = no box. */
    val subtitleBackgroundColor: Int = 0x00000000,
    /** Subtitle edge style: 0 = none, 1 = outline, 2 = drop shadow. */
    val subtitleEdge: Int = 1,
    /** 0 = low (default), 1 = middle, 2 = high above the bottom edge. */
    val subtitlePosition: Int = 0,
    /** Android 12+: take accent colors from the wallpaper (Material You). */
    val dynamicColor: Boolean = false,
    /** Also list videos in dot-named / `.nomedia` folders (needs All files access on Android 11+). */
    val showHidden: Boolean = false,
)

/** Audio path delay used to keep sound aligned with interpolated video. */
interface AudioLatencySink {
    fun setDelayUs(delayUs: Long)
}

