package com.grokplayer.ui.shell

import androidx.media3.exoplayer.ExoPlayer

/**
 * Read by MainActivity for picture-in-picture. The player engine writes these
 * fields. Do not rename them.
 *
 * Writes happen on the main thread; [onChanged] lets MainActivity refresh its
 * PictureInPictureParams (auto-enter on API 31+) as soon as playback state moves.
 */
object ShellBridge {
    @Volatile var activePlayer: ExoPlayer? = null
        set(value) {
            field = value
            notifyChanged()
        }

    @Volatile var allowPip: Boolean = true
        set(value) {
            val changed = field != value
            field = value
            if (changed) notifyChanged()
        }

    @Volatile var playing: Boolean = false
        set(value) {
            val changed = field != value
            field = value
            if (changed) notifyChanged()
        }

    @Volatile var onChanged: (() -> Unit)? = null

    fun notifyChanged() {
        onChanged?.invoke()
    }
}
