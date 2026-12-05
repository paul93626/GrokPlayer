@file:OptIn(UnstableApi::class)

package com.grokplayer.player

import android.app.Application
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.Surface
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession
import com.grokplayer.R
import kotlinx.coroutines.CancellationException
import com.grokplayer.MainActivity
import com.grokplayer.data.persistBookmarkWithRecovery
import com.grokplayer.data.UserPreferences
import com.grokplayer.data.VideoRepository
import com.grokplayer.domain.AspectMode
import com.grokplayer.domain.DecoderPreference
import com.grokplayer.domain.UserPrefs
import com.grokplayer.domain.VideoItem
import com.grokplayer.interp.InterpolationHost
import com.grokplayer.interp.createInterpolationHost
import com.grokplayer.ui.shell.ShellBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

data class PlayerUiState(
    val playing: Boolean = false,
    val playWhenReady: Boolean = false,
    val buffering: Boolean = false,
    val ended: Boolean = false,
    val hasMedia: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val title: String = "",
    /** URI of the current media item, used for seek preview thumbnails. */
    val mediaUri: String? = null,
    val speed: Float = 1f,
    val aspect: AspectMode = AspectMode.FIT,
    val errorText: String? = null,
    val bookmarkRecoveryWarning: Boolean = false,
    /** PlaybackException.errorCode of [errorText], 0 when there is no error. */
    val errorCode: Int = 0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoMime: String? = null,
    val audioMime: String? = null,
    val audioSessionId: Int = 0,
    val cues: List<Cue> = emptyList(),
    val subtitleDelayMs: Long = 0L,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val abA: Long? = null,
    val abB: Long? = null,
    val sleepMinutes: Int = 0,
    val tracksGeneration: Int = 0,
)

data class PlayerTrack(
    val groupIndex: Int,
    val trackIndex: Int,
    val language: String?,
    val name: String?,
    val mimeType: String?,
    val channelCount: Int,
    val selected: Boolean,
)

data class EqPreset(val index: Int, val name: String)

private val MovieAudioAttributes: AudioAttributes = AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
    .build()

data class EqBand(
    val index: Int,
    val centerHz: Int,
    val level: Int,
    val minLevel: Int,
    val maxLevel: Int,
)

data class EqualizerUi(
    val ready: Boolean = false,
    val presets: List<EqPreset> = emptyList(),
    val bands: List<EqBand> = emptyList(),
    val currentPreset: Int = -1,
)

/**
 * Pops every pending cue group due at [positionMs] (shifted by [delayMs]) and returns the
 * last popped one, so a later group is never overwritten by an earlier one. Null if none is due.
 */
internal fun dueCues(pending: ArrayDeque<CueGroup>, positionMs: Long, delayMs: Long): CueGroup? {
    var due: CueGroup? = null
    while (pending.isNotEmpty() && pending.first().presentationTimeUs / 1000L + delayMs <= positionMs) {
        due = pending.removeFirst()
    }
    return due
}

@UnstableApi
class PlayerEngine(
    private val application: Application,
    private val preferences: UserPreferences,
    private val repository: VideoRepository,
    private val scope: CoroutineScope,
) : PlaybackControls {
    private val latency = LatencyAudioProcessor()
    private var decoder: DecoderPreference = DecoderPreference.AUTO
    val host: InterpolationHost = createInterpolationHost(application, latency)
    private var exo: ExoPlayer = buildPlayer()
    val player: ExoPlayer
        get() = exo

    /**
     * Publishes the player to the system: lock screen, media card, Bluetooth and
     * headset buttons, Wear and Android Auto controllers all drive [exo] through it.
     */
    private val mediaSession: MediaSession = MediaSession.Builder(application, exo)
        // Unique per engine: two player screens briefly overlapping must not collide.
        .setId("grokplayer-${System.nanoTime()}")
        .setSessionActivity(
            PendingIntent.getActivity(
                application,
                0,
                Intent(application, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _equalizer = MutableStateFlow(EqualizerUi())
    val equalizerState: StateFlow<EqualizerUi> = _equalizer.asStateFlow()

    private var equalizer: Equalizer? = null
    private var equalizerSession: Int = 0
    private var lastPrefs: UserPrefs? = null
    private val ownerToken = Any()
    private val requests = PlaybackRequestGate()
    private var playbackJob: Job? = null
    private var pendingPreparation: (() -> Unit)? = null
    private val displayTitles = mutableMapOf<String, String>()
    fun ownsPlayback(): Boolean = !released && ActivePlayback.owns(ownerToken)
    private var loadedUris: List<String> = emptyList()
    private var loadedIndex: Int = -1
    private var released = false
    private var rebuilding = false
    private var displaySurface: Surface? = null
    private var displayW = 0
    private var displayH = 0
    private var subtitleDelayMs = 0L
    /** Cue groups held back by [subtitleDelayMs]; drained by [dueCues] from [publishProgress]. */
    private val pendingCues = ArrayDeque<CueGroup>()
    private var abA: Long? = null
    private var abB: Long? = null
    private var abMediaKey: String? = null
    private var lastAbSeekAt = 0L
    private var lastBookmarkAt = 0L
    private var sleepJob: Job? = null
    private val bookmarkMutex = Mutex()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (released) return
            if (ownsPlayback()) { ActivePlayback.playing = isPlaying; ShellBridge.playing = isPlaying }
            _state.update { it.copy(playing = isPlaying) }
            if (ownsPlayback()) ActivePlayback.notifyChanged()
            if (!isPlaying) saveBookmarkAsync(force = true)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (released) return
            _state.update { it.copy(playWhenReady = playWhenReady) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (released) return
            val ended = playbackState == Player.STATE_ENDED
            val buffering = playbackState == Player.STATE_BUFFERING
            _state.update {
                it.copy(
                    buffering = buffering,
                    ended = ended,
                    errorText = if (playbackState == Player.STATE_READY) null else it.errorText,
                    errorCode = if (playbackState == Player.STATE_READY) 0 else it.errorCode,
                )
            }
            if (playbackState == Player.STATE_READY) {
                captureFormats()
                val session = player.audioSessionId
                if (session != 0) {
                    _state.update { it.copy(audioSessionId = session) }
                    attachEqualizer(session)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (released) return
            _state.update { it.copy(errorText = describe(error), errorCode = error.errorCode, buffering = false) }
        }

        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
            if (released) return
            val width = videoSize.width.coerceAtLeast(0)
            val height = videoSize.height.coerceAtLeast(0)
            if (width == 0 || height == 0) return
            _state.update { it.copy(videoWidth = width, videoHeight = height) }
            host.setVideoSize(width, height)
            ShellBridge.notifyChanged()
        }

        override fun onCues(cueGroup: CueGroup) {
            if (released) return
            if (subtitleDelayMs > 0L) {
                pendingCues.addLast(cueGroup)
                return
            }
            _state.update { it.copy(cues = cueGroup.cues) }
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            // Seeks from the media session or system controls bypass seekTo, so catch them here too.
            if (released || reason != Player.DISCONTINUITY_REASON_SEEK) return
            clearDelayedCues()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (released) return
            _state.update { it.copy(audioSessionId = audioSessionId) }
            if (audioSessionId != 0) attachEqualizer(audioSessionId)
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (released) return
            autoSelectSubtitle(tracks)
            captureFormats()
            _state.update { it.copy(tracksGeneration = it.tracksGeneration + 1) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (released) return
            // Unconditional: a repeat-one replay keeps the same key but must not inherit stale groups.
            pendingCues.clear()
            val key = mediaItem?.localConfiguration?.uri?.toString()
            if (key != abMediaKey) {
                abA = null
                abB = null
                abMediaKey = key
                subtitleDelayMs = 0L
                _state.update {
                    it.copy(
                        abA = null,
                        abB = null,
                        cues = emptyList(),
                        subtitleDelayMs = 0L,
                        // Keep the frame size: ExoPlayer only reports it again when it changes,
                        // so zeroing here left the next same-size video without its quality badge.
                        videoMime = null,
                        audioMime = null,
                    )
                }
            }
            publishIdentity(notify = true)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (released) return
            _state.update { it.copy(repeatMode = repeatMode) }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            if (released) return
            host.setPlaybackSpeed(playbackParameters.speed)
            _state.update { it.copy(speed = playbackParameters.speed) }
        }
    }

    init {
        exo.addListener(listener)
        host.attach(exo)
        ActivePlayback.claim(ownerToken, this, mediaSession)
        ShellBridge.activePlayer = exo
        scope.launch {
            while (isActive && !released) {
                publishProgress()
                delay(200)
            }
        }
    }

    fun controls(): PlaybackControls = this

    fun playAll(items: List<VideoItem>, index: Int) {
        if (released || !ownsPlayback() || items.isEmpty()) return
        val request = requests.next()
        playbackJob?.cancel()
        val safeIndex = index.coerceIn(0, items.lastIndex)
        val snapshot = items.toList()
        val keys = snapshot.map { it.uri.toString() }
        if (keys == loadedUris && safeIndex == loadedIndex && player.playerError == null && _state.value.errorText == null) { pendingPreparation = null; return }
        preparePlayback(request, snapshot[safeIndex].uri, keys, safeIndex) {
            snapshot.map { mediaItem(it.uri, it.displayName) }
        }
    }

    fun playSingle(uri: Uri, title: String) {
        if (released || !ownsPlayback()) return
        val request = requests.next()
        playbackJob?.cancel()
        val keys = listOf(uri.toString())
        if (loadedUris == keys && loadedIndex == 0 && player.playerError == null && _state.value.errorText == null) { pendingPreparation = null; return }
        preparePlayback(request, uri, keys, 0) {
            listOf(mediaItem(uri, title.ifBlank { uri.lastPathSegment ?: "" }))
        }
    }

    private fun preparePlayback(request: Long, uri: Uri, keys: List<String>, index: Int, items: () -> List<MediaItem>) {
        pendingPreparation = { preparePlayback(requests.next(), uri, keys, index, items) }
        _state.update { it.copy(hasMedia = true, errorText = null, errorCode = 0) }
        playbackJob = scope.launch {
            try {
                val start = resumePositionMs(uri)
                val sidecars = withContext(Dispatchers.IO) {
                    keys.associateWith { findSidecarSubtitle(application, Uri.parse(it)) }
                }
                withContext(Dispatchers.Main.immediate) {
                    if (!requests.mayStart(request, ownsPlayback(), released)) return@withContext
                    beginPlayback(items().map { withSidecar(it, sidecars[it.mediaId]) }, index, start)
                    loadedUris = keys
                    loadedIndex = index
                    pendingPreparation = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (requests.mayStart(request, ownsPlayback(), released)) {
                    _state.update { it.copy(errorText = error.message ?: "Unable to open media", errorCode = PlaybackException.ERROR_CODE_UNSPECIFIED) }
                }
            }
        }
    }

    fun applyPrefs(prefs: UserPrefs) {
        if (released) return
        val titlePrivacyChanged = lastPrefs?.protectMediaTitles != prefs.protectMediaTitles
        lastPrefs = prefs
        if (ownsPlayback()) ActivePlayback.protectTitle = prefs.protectMediaTitles
        if (titlePrivacyChanged) {
            for (index in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(index)
                val original = displayTitles[item.localConfiguration?.uri.toString()] ?: item.mediaMetadata.title?.toString().orEmpty()
                player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(
                    item.mediaMetadata.buildUpon().setTitle(systemTitle(original)).build(),
                ).build())
            }
            publishIdentity(notify = true)
        }
        host.setMode(prefs.interpolationMode)
        host.setTargetFps(prefs.targetFps)
        host.setPlaybackSpeed(player.playbackParameters.speed)
        if (ownsPlayback()) ShellBridge.allowPip = prefs.autoPip
        if (prefs.decoder != decoder) {
            decoder = prefs.decoder
            rebuildPlayer()
        }
    }

    fun attachDisplay(surface: Surface?) {
        displaySurface = surface
        if (!released) host.setDisplaySurface(surface)
    }

    fun setDisplaySize(width: Int, height: Int) {
        displayW = width
        displayH = height
        if (!released) host.setDisplaySize(width, height)
    }

    /** Copies the current video frame from the display surface into Pictures/GrokPlayer. [onDone] runs on the main thread. */
    fun saveScreenshot(context: Context, onDone: (Boolean) -> Unit) {
        val surface = displaySurface
        val width = _state.value.videoWidth
        val height = _state.value.videoHeight
        if (released || surface == null || width <= 0 || height <= 0) {
            onDone(false)
            return
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(surface, bitmap, { result ->
            if (result != PixelCopy.SUCCESS) {
                bitmap.recycle()
                onDone(false)
            } else {
                scope.launch(Dispatchers.IO) {
                    val saved = saveBitmapToMediaStore(context, bitmap)
                    bitmap.recycle()
                    withContext(Dispatchers.Main) { onDone(saved) }
                }
            }
        }, Handler(Looper.getMainLooper()))
    }

    // note: positive delay only; showing cues earlier needs lookahead media3 doesn't expose.
    /** Subtitle delay in ms, clamped to 0..10 s. */
    fun setSubtitleDelay(ms: Long) {
        if (released) return
        val safe = ms.coerceIn(0L, 10_000L)
        subtitleDelayMs = safe
        pendingCues.clear()
        _state.update { it.copy(subtitleDelayMs = safe, cues = emptyList()) }
    }

    private fun clearDelayedCues() {
        pendingCues.clear()
        if (subtitleDelayMs == 0L) return
        _state.update { it.copy(cues = emptyList()) }
    }

    fun setAspect(mode: AspectMode) {
        if (released) return
        host.setAspectMode(mode)
        _state.update { it.copy(aspect = mode) }
    }

    fun seekTo(positionMs: Long) {
        if (released) return
        val dur = positiveDuration(player.duration)
        val target = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        player.seekTo(target)
        clearDelayedCues()
        _state.update { it.copy(positionMs = target, ended = false) }
    }

    fun seekBy(deltaMs: Long) {
        if (released) return
        seekTo(player.currentPosition + deltaMs)
    }

    fun setSpeed(speed: Float) {
        if (released) return
        val safe = speed.coerceIn(0.25f, 4f)
        player.playbackParameters = PlaybackParameters(safe)
        host.setPlaybackSpeed(safe)
        _state.update { it.copy(speed = safe) }
    }

    fun cycleRepeat() {
        if (released) return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun retry() {
        if (released) return
        _state.update { it.copy(errorText = null, errorCode = 0, ended = false, buffering = true) }
        if (player.playerError != null) {
            rebuildPlayer()
            return
        }
        val prepared = runCatching {
            player.prepare()
            player.play()
        }
        if (prepared.isFailure) rebuildPlayer()
    }

    fun markAb(pointB: Boolean) {
        if (released) return
        val pos = player.currentPosition.coerceAtLeast(0L)
        abMediaKey = currentUriKey()
        if (pointB) abB = pos else abA = pos
        _state.update { it.copy(abA = abA, abB = abB) }
    }

    fun clearAb() {
        abA = null
        abB = null
        _state.update { it.copy(abA = null, abB = null) }
    }

    fun setSleepMinutes(minutes: Int) {
        sleepJob?.cancel()
        sleepJob = null
        if (minutes <= 0 || released) {
            _state.update { it.copy(sleepMinutes = 0) }
            return
        }
        _state.update { it.copy(sleepMinutes = minutes) }
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            if (!released) pause()
            _state.update { it.copy(sleepMinutes = 0) }
        }
    }

    fun tracks(type: Int): List<PlayerTrack> {
        if (released) return emptyList()
        val groups = player.currentTracks.groups
        val out = ArrayList<PlayerTrack>()
        for (groupIndex in groups.indices) {
            val group = groups[groupIndex]
            if (group.type != type) continue
            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                out.add(
                    PlayerTrack(
                        groupIndex = groupIndex,
                        trackIndex = trackIndex,
                        language = format.language,
                        name = format.label,
                        mimeType = format.sampleMimeType,
                        channelCount = format.channelCount,
                        selected = group.isTrackSelected(trackIndex),
                    ),
                )
            }
        }
        return out
    }

    fun selectTrack(groupIndex: Int, trackIndex: Int) {
        if (released) return
        val groups = player.currentTracks.groups
        if (groupIndex !in groups.indices) return
        val group = groups[groupIndex]
        if (trackIndex !in 0 until group.length) return
        val selector = player.trackSelector as? DefaultTrackSelector ?: return
        selector.parameters = selector.buildUponParameters()
            .setTrackTypeDisabled(group.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
    }

    /**
     * ExoPlayer only turns on subtitles flagged default/forced or matching a preferred
     * language, so most MKV rips start silent-captioned. Pick one like other players do:
     * the device language first, else the first playable track. Skipped once the user
     * turned subtitles off or something is already showing.
     */
    private fun autoSelectSubtitle(tracks: Tracks) {
        val selector = player.trackSelector as? DefaultTrackSelector ?: return
        val params = selector.parameters
        if (C.TRACK_TYPE_TEXT in params.disabledTrackTypes || tracks.isTypeSelected(C.TRACK_TYPE_TEXT)) return
        val text = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
        if (text.isEmpty()) return
        val language = java.util.Locale.getDefault().language
        val candidates = text.flatMap { group -> (0 until group.length).filter(group::isTrackSupported).map { group to it } }
        val (group, index) = candidates.firstOrNull { (g, i) -> g.getTrackFormat(i).language?.startsWith(language) == true }
            ?: candidates.firstOrNull()
            ?: return
        selector.parameters = params.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
    }

    fun disableSubtitles() {
        if (released) return
        val selector = player.trackSelector as? DefaultTrackSelector ?: return
        selector.parameters = selector.buildUponParameters()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .build()
    }

    fun loadExternalSubtitle(uri: Uri) {
        if (released) return
        try {
            application.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: Exception) {
        }
        val current = player.currentMediaItem ?: return
        val subtitle = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(subtitleMime(uri))
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val rebuilt = current.buildUpon()
            .setSubtitleConfigurations(listOf(subtitle))
            .build()
        val position = player.currentPosition.coerceAtLeast(0L)
        val index = player.currentMediaItemIndex
        val count = player.mediaItemCount
        if (count <= 1 || index < 0) {
            player.setMediaItem(rebuilt, position)
        } else {
            val items = ArrayList<MediaItem>(count)
            for (i in 0 until count) {
                items.add(if (i == index) rebuilt else player.getMediaItemAt(i))
            }
            player.setMediaItems(items, index, position)
        }
        val selector = player.trackSelector as? DefaultTrackSelector
        if (selector != null) {
            selector.parameters = selector.buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .build()
        }
        player.prepare()
        player.play()
    }

    fun setEqualizerBand(band: Int, level: Int) {
        val effect = equalizer ?: return
        try {
            effect.setBandLevel(band.toShort(), level.toShort())
        } catch (_: Exception) {
            return
        }
        publishEqualizer()
    }

    fun setEqualizerPreset(index: Int) {
        val effect = equalizer ?: return
        try {
            effect.usePreset(index.toShort())
        } catch (_: Exception) {
            return
        }
        publishEqualizer()
    }

    override fun togglePlay() {
        if (player.isPlaying) pause() else play()
    }

    override fun play() {
        if (released || !ownsPlayback()) return
        pendingPreparation?.let { retry -> playbackJob?.cancel(); retry(); return }
        when (player.playbackState) {
            Player.STATE_IDLE -> player.prepare()
            Player.STATE_ENDED -> player.seekTo(0)
            Player.STATE_BUFFERING, Player.STATE_READY -> Unit
        }
        player.play()
    }

    override fun pause() {
        if (released) return
        requests.next()
        playbackJob?.cancel()
        player.pause()
        saveBookmarkAsync(force = true)
    }

    override fun stop() {
        if (released) return
        requests.next()
        playbackJob?.cancel()
        pendingPreparation = null
        saveBookmarkAsync(force = true)
        player.stop()
        if (ownsPlayback()) { ActivePlayback.playing = false; ShellBridge.playing = false }
        _state.update { it.copy(playing = false, playWhenReady = false, buffering = false) }
        if (ownsPlayback()) ActivePlayback.notifyChanged()
    }

    override fun next() {
        if (released) return
        player.seekToNext()
    }

    override fun previous() {
        if (released) return
        player.seekToPrevious()
    }

    fun release() {
        if (released) return
        released = true
        requests.next()
        playbackJob?.cancel()
        pendingPreparation = null
        val key = runCatching { currentUriKey() }.getOrNull()
        val position = runCatching { exo.currentPosition }.getOrDefault(0L)
        val duration = runCatching { positiveDuration(exo.duration) }.getOrDefault(0L)
        if (key != null) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                withContext(NonCancellable) {
                    bookmarkMutex.withLock { writeBookmark(key, position, duration) }
                }
            }
        }
        sleepJob?.cancel()
        if (ActivePlayback.release(ownerToken)) {
            ActivePlayback.notifyChanged()
            if (ShellBridge.activePlayer === exo) {
                ShellBridge.activePlayer = null
                ShellBridge.playing = false
            }
            runCatching { application.stopService(android.content.Intent(application, PlaybackService::class.java)) }
        }
        host.release()
        releaseEqualizer()
        runCatching { mediaSession.release() }
        exo.removeListener(listener)
        exo.release()
    }

    private fun beginPlayback(items: List<MediaItem>, index: Int, startMs: Long) {
        if (items.isEmpty() || released) return
        wakeFor(items.mapNotNull { it.localConfiguration?.uri })
        _state.update { it.copy(hasMedia = true, errorText = null, errorCode = 0, ended = false) }
        player.setMediaItems(items)
        player.seekTo(index.coerceIn(0, items.lastIndex), startMs.coerceAtLeast(0L))
        player.prepare()
        player.play()
        publishIdentity(notify = true)
    }

    private suspend fun resumePositionMs(uri: Uri): Long {
        val prefs = preferences.current()
        if (!prefs.resumeEnabled) return 0L
        val mark = repository.bookmarkFor(uri.toString()) ?: return 0L
        val position = mark.positionMs
        val duration = mark.durationMs
        return if (position >= 5_000L && (duration <= 0L || position < duration - 10_000L)) {
            position
        } else {
            0L
        }
    }

    private fun rebuildPlayer() {
        if (released || rebuilding) return
        rebuilding = true
        try {
            val old = exo
            val count = old.mediaItemCount
            val items = ArrayList<MediaItem>(count)
            for (i in 0 until count) items.add(old.getMediaItemAt(i))
            val index = old.currentMediaItemIndex
            val position = old.currentPosition.coerceAtLeast(0L)
            val playWhenReady = old.playWhenReady
            val repeat = old.repeatMode
            val speed = old.playbackParameters
            val trackParameters = (old.trackSelector as? DefaultTrackSelector)?.parameters
            old.removeListener(listener)
            host.detach()
            releaseEqualizer()
            old.release()
            val created = buildPlayer()
            exo = created
            created.addListener(listener)
            mediaSession.player = created
            // Keep the user's audio/subtitle choices (overrides, subtitles off) across a decoder switch.
            if (trackParameters != null) {
                (created.trackSelector as? DefaultTrackSelector)?.parameters = trackParameters
            }
            if (ownsPlayback()) ShellBridge.activePlayer = created
            host.attach(created)
            host.setDisplaySurface(displaySurface)
            if (displayW > 0 && displayH > 0) host.setDisplaySize(displayW, displayH)
            host.setAspectMode(_state.value.aspect)
            val width = _state.value.videoWidth
            val height = _state.value.videoHeight
            if (width > 0 && height > 0) host.setVideoSize(width, height)
            lastPrefs?.let {
                host.setMode(it.interpolationMode)
                host.setTargetFps(it.targetFps)
            }
            created.playbackParameters = speed
            host.setPlaybackSpeed(speed.speed)
            created.repeatMode = repeat
            if (items.isNotEmpty()) {
                wakeFor(items.mapNotNull { it.localConfiguration?.uri })
                val safeIndex = if (index < 0) 0 else index.coerceAtMost(items.lastIndex)
                created.setMediaItems(items)
                created.seekTo(safeIndex, position)
                created.prepare()
                created.playWhenReady = playWhenReady
            }
        } finally {
            rebuilding = false
        }
    }

    private fun buildPlayer(): ExoPlayer {
        val renderers = GrokRenderersFactory(application, latency, decoder)
        return ExoPlayer.Builder(application)
            .setRenderersFactory(renderers)
            // handleAudioFocus = true: pause on calls / other media, duck for navigation prompts.
            .setAudioAttributes(MovieAudioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
            .build()
    }

    private fun wakeFor(uris: List<Uri>) {
        if (released) return
        val network = uris.any { uri ->
            val scheme = uri.scheme?.lowercase()
            scheme == "http" || scheme == "https"
        }
        player.setWakeMode(if (network) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
    }

    private fun publishProgress() {
        if (released || rebuilding) return
        val exoPlayer = player
        val position = exoPlayer.currentPosition.coerceAtLeast(0L)
        val duration = positiveDuration(exoPlayer.duration)
        val buffered = exoPlayer.bufferedPosition.coerceAtLeast(0L)
        _state.update { current ->
            if (current.positionMs == position && current.durationMs == duration && current.bufferedMs == buffered) {
                current
            } else {
                current.copy(positionMs = position, durationMs = duration, bufferedMs = buffered)
            }
        }
        if (pendingCues.isNotEmpty()) {
            dueCues(pendingCues, position, subtitleDelayMs)?.let { due -> _state.update { it.copy(cues = due.cues) } }
        }
        val start = abA
        val end = abB
        if (start != null && end != null && end > start && position >= end) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastAbSeekAt > 400L) {
                lastAbSeekAt = now
                exoPlayer.seekTo(start)
            }
        }
        if (exoPlayer.isPlaying) saveBookmarkAsync(force = false)
    }

    private fun saveBookmarkAsync(force: Boolean) {
        if (released) return
        val key = currentUriKey() ?: return
        val position = player.currentPosition
        val duration = positiveDuration(player.duration)
        val unknown = duration <= 0L
        val inWindow = position >= 1_000L && (unknown || position <= duration - 1_000L)
        if (!inWindow) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && now - lastBookmarkAt < 5_000L) return
        lastBookmarkAt = now
        scope.launch {
            bookmarkMutex.withLock {
                writeBookmark(key, position, duration)
            }
        }
    }

    private suspend fun writeBookmark(key: String, positionMs: Long, durationMs: Long) {
        if (key.isBlank() || positionMs < 1_000L) return
        val unknown = durationMs <= 0L
        if (!unknown && positionMs > durationMs - 1_000L) return
        persistBookmarkWithRecovery(
            save = { repository.saveBookmark(key, positionMs, if (unknown) 0L else durationMs) },
            onRecovery = { _state.update { it.copy(bookmarkRecoveryWarning = true) } },
        )
    }

    private fun publishIdentity(notify: Boolean) {
        if (released) return
        val title = displayTitles[player.currentMediaItem?.localConfiguration?.uri.toString()]
            ?: player.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
            ?: player.currentMediaItem?.localConfiguration?.uri?.lastPathSegment?.let(Uri::decode)
            ?: ""
        val visibleTitle = systemTitle(title)
        val changed = ActivePlayback.title != visibleTitle
        if (ownsPlayback()) ActivePlayback.title = visibleTitle
        val mediaUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
        _state.update { it.copy(title = title, mediaUri = mediaUri, hasMedia = it.hasMedia || title.isNotBlank() || player.mediaItemCount > 0) }
        if (notify && changed && ownsPlayback()) ActivePlayback.notifyChanged()
    }

    private fun captureFormats() {
        if (released) return
        val video = player.videoFormat
        val audio = player.audioFormat
        _state.update { current ->
            current.copy(
                videoMime = video?.sampleMimeType ?: current.videoMime,
                audioMime = audio?.sampleMimeType ?: current.audioMime,
            )
        }
    }

    private fun currentUriKey(): String? {
        val item = player.currentMediaItem ?: return null
        val uri = item.localConfiguration?.uri?.toString()
        return (uri ?: item.mediaId).takeIf { it.isNotBlank() }
    }

    private fun systemTitle(title: String): String =
        if (lastPrefs?.protectMediaTitles != false) application.getString(R.string.player_notification_title) else title

    private fun mediaItem(uri: Uri, title: String): MediaItem {
        displayTitles[uri.toString()] = title
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(uri.toString())
            .setMediaMetadata(MediaMetadata.Builder().setTitle(systemTitle(title)).build())
            .build()
    }

    private fun withSidecar(item: MediaItem, subtitle: java.io.File?): MediaItem {
        if (subtitle == null) return item
        val uri = Uri.fromFile(subtitle)
        val config = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(subtitleMime(uri))
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        return item.buildUpon().setSubtitleConfigurations(listOf(config)).build()
    }

    private fun subtitleMime(uri: Uri): String {
        val leaf = Uri.decode(uri.lastPathSegment ?: uri.toString()).substringBefore('?').lowercase()
        val ext = leaf.substringAfterLast('.', "")
        return when (ext) {
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "vtt", "webvtt" -> MimeTypes.TEXT_VTT
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            else -> {
                val type = application.contentResolver.getType(uri)?.lowercase()
                when {
                    type == null -> MimeTypes.APPLICATION_SUBRIP
                    "vtt" in type -> MimeTypes.TEXT_VTT
                    "ssa" in type || "ass" in type -> MimeTypes.TEXT_SSA
                    else -> MimeTypes.APPLICATION_SUBRIP
                }
            }
        }
    }

    private fun attachEqualizer(sessionId: Int) {
        if (sessionId == 0 || released) return
        if (sessionId == equalizerSession && equalizer != null) return
        releaseEqualizer()
        try {
            val created = Equalizer(0, sessionId)
            created.enabled = true
            equalizer = created
            equalizerSession = sessionId
            publishEqualizer()
        } catch (_: Exception) {
            equalizer = null
            equalizerSession = 0
            _equalizer.value = EqualizerUi()
        }
    }

    private fun publishEqualizer() {
        val effect = equalizer
        if (effect == null) {
            _equalizer.value = EqualizerUi()
            return
        }
        try {
            val range = effect.bandLevelRange
            val minLevel = range.getOrElse(0) { 0 }.toInt()
            val maxLevel = range.getOrElse(1) { 0 }.toInt()
            val presetCount = effect.numberOfPresets.toInt()
            val bandCount = effect.numberOfBands.toInt()
            val presets = ArrayList<EqPreset>(presetCount)
            for (index in 0 until presetCount) {
                presets.add(EqPreset(index, effect.getPresetName(index.toShort()).replace("\u0000", "")))
            }
            val bands = ArrayList<EqBand>(bandCount)
            for (index in 0 until bandCount) {
                val milliHz = effect.getCenterFreq(index.toShort())
                bands.add(
                    EqBand(
                        index = index,
                        centerHz = milliHz / 1000,
                        level = effect.getBandLevel(index.toShort()).toInt(),
                        minLevel = minLevel,
                        maxLevel = maxLevel,
                    ),
                )
            }
            val currentPreset = try {
                effect.currentPreset.toInt()
            } catch (_: Exception) {
                -1
            }
            _equalizer.value = EqualizerUi(
                ready = true,
                presets = presets,
                bands = bands,
                currentPreset = currentPreset,
            )
        } catch (_: Exception) {
            _equalizer.value = EqualizerUi()
        }
    }

    private fun releaseEqualizer() {
        val current = equalizer
        equalizer = null
        equalizerSession = 0
        if (current != null) {
            try {
                current.release()
            } catch (_: Exception) {
            }
        }
        _equalizer.value = EqualizerUi()
    }

    private fun saveBitmapToMediaStore(context: Context, bitmap: Bitmap): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "GrokPlayer_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/GrokPlayer")
            }
        }
        return try {
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            val written = resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
            if (!written) runCatching { resolver.delete(uri, null, null) }
            written
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun describe(error: PlaybackException): String {
        val message = error.message
        if (!message.isNullOrBlank()) return message
        return runCatching { PlaybackException.getErrorCodeName(error.errorCode) }
            .getOrElse { error.errorCode.toString() }
    }

    private fun positiveDuration(durationMs: Long): Long {
        return if (durationMs <= 0L || durationMs == C.TIME_UNSET) 0L else durationMs
    }
}

