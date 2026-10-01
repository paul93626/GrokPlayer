package com.grokplayer.player

import org.junit.Assert.*
import org.junit.Test

class PlaybackGuardsTest {
    @Test fun latestRequestWinsInReverseCompletionOrder() {
        val gate = PlaybackRequestGate()
        val a = gate.next()
        val b = gate.next()
        assertTrue(gate.isCurrent(b))
        assertFalse(gate.isCurrent(a))
    }
    @Test fun releaseInvalidatesPendingPreparation() {
        val gate = PlaybackRequestGate()
        val pending = gate.next()
        gate.next()
        assertFalse(gate.isCurrent(pending))
    }
    @Test fun previousEngineCannotReleaseTheCurrentOwner() {
        val ownership = PlaybackOwner()
        val a = Any(); val b = Any()
        ownership.claim(a); ownership.claim(b)
        assertFalse(ownership.release(a))
        assertTrue(ownership.owns(b))
        assertTrue(ownership.release(b))
        assertFalse(ownership.owns(b))
    }
    @Test fun equalButDistinctTokensNeverShareOwnership() {
        data class Token(val id: Int)
        val ownership = PlaybackOwner()
        val a = Token(1); val b = Token(1)
        ownership.claim(a)
        assertFalse(ownership.owns(b))
        assertFalse(ownership.release(b))
        assertTrue(ownership.owns(a))
    }
    @Test fun suspendedOldOwnerCannotBeginPlayback() {
        val gate = PlaybackRequestGate(); val owner = PlaybackOwner()
        val a = Any(); val b = Any(); owner.claim(a); val request = gate.next()
        owner.claim(b)
        assertFalse(gate.mayStart(request, owner.owns(a), released = false))
    }
    @Test fun pauseInvalidatesPendingStartEvenIfResumeReadIgnoresCancellation() {
        val gate = PlaybackRequestGate(); val pending = gate.next()
        gate.next() // explicit pause, stop or lifecycle pause
        assertFalse(gate.mayStart(pending, ownsPlayback = true, released = false))
        val retry = gate.next() // explicit play creates a new preparation
        assertTrue(gate.mayStart(retry, ownsPlayback = true, released = false))
    }
}
