package com.grokplayer.player

/** Main-thread request generation: an older suspended result can never publish. */
internal class PlaybackRequestGate {
    private var generation = 0L
    fun next(): Long = ++generation
    fun isCurrent(request: Long): Boolean = request == generation
    fun mayStart(request: Long, ownsPlayback: Boolean, released: Boolean): Boolean =
        isCurrent(request) && ownsPlayback && !released
}

/** Tokens use identity, never equals(), so replacing an engine cannot share ownership. */
internal class PlaybackOwner {
    private var current: Any? = null
    @Synchronized fun claim(owner: Any) { current = owner }
    @Synchronized fun owns(owner: Any): Boolean = current === owner
    @Synchronized fun release(owner: Any): Boolean {
        if (current !== owner) return false
        current = null
        return true
    }
}
