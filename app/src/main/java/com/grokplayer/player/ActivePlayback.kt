package com.grokplayer.player

import androidx.media3.session.MediaSession

/**
 * Process-wide bridge between the player engine, the foreground service,
 * and the notification receiver. Field names are stable. Do not rename them.
 */
object PlaybackContract {
    const val CHANNEL_ID = "grokplayer_playback"
    const val NOTIFICATION_ID = 41
    const val ACTION_PLAY = "com.grokplayer.action.PLAY"
    const val ACTION_PAUSE = "com.grokplayer.action.PAUSE"
    const val ACTION_NEXT = "com.grokplayer.action.NEXT"
    const val ACTION_PREV = "com.grokplayer.action.PREV"
    const val ACTION_STOP = "com.grokplayer.action.STOP"
}

interface PlaybackControls {
    fun togglePlay()
    fun play()
    fun pause()
    fun stop()
    fun next()
    fun previous()
}

object ActivePlayback {
    private val ownership = PlaybackOwner()
    fun owns(owner: Any): Boolean = ownership.owns(owner)
    @Synchronized fun claim(owner: Any, controls: PlaybackControls, session: MediaSession) {
        ownership.claim(owner)
        this.controls = controls
        this.session = session
        title = ""
        playing = false
        backgroundWanted = false
    }
    @Synchronized fun release(owner: Any): Boolean {
        if (!ownership.release(owner)) return false
        controls = null
        session = null
        title = ""
        playing = false
        backgroundWanted = false
        return true
    }
    @Volatile var protectTitle: Boolean = true

    @Volatile var controls: PlaybackControls? = null
    @Volatile var title: String = ""
    @Volatile var playing: Boolean = false

    /** Engine-owned session; the service attaches it to the MediaStyle notification. */
    @Volatile var session: MediaSession? = null

    /**
     * Whether background playback is still wanted. The service checks it right after
     * [android.app.Service.startForeground], so a return to the app that races a
     * pending start stops the service cleanly instead of crashing it.
     */
    @Volatile var backgroundWanted: Boolean = false

    /** True between the service's startForeground and onDestroy. */
    @Volatile var serviceRunning: Boolean = false

    /** Set by [PlaybackService] so the engine can ask for a notification rebuild. */
    @Volatile var refreshNotification: (() -> Unit)? = null

    fun notifyChanged() {
        refreshNotification?.invoke()
    }
}

