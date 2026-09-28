package com.grokplayer.interp.algo

class FrameClock {
    private val pts = LongArray(CAPACITY)
    private var count = 0

    fun reset() {
        count = 0
    }

    fun push(ptsUs: Long) {
        if (count > 0 && ptsUs <= pts[count - 1]) {
            count = 0
        }
        if (count == CAPACITY) {
            System.arraycopy(pts, 1, pts, 0, CAPACITY - 1)
            count = CAPACITY - 1
        }
        pts[count] = ptsUs
        count++
    }

    fun bracket(targetUs: Long): Bracket? {
        if (count < 2) return null
        val first = pts[0]
        val last = pts[count - 1]
        if (targetUs < first || targetUs >= last) return null
        for (i in 0 until count - 1) {
            val older = pts[i]
            val newer = pts[i + 1]
            if (targetUs < older || targetUs >= newer) continue
            val gap = newer - older
            if (gap < MIN_GAP_US || gap > MAX_GAP_US) return null
            val t = ((targetUs - older).toFloat() / gap.toFloat()).coerceIn(0f, 1f)
            return Bracket(older, newer, t)
        }
        return null
    }

    data class Bracket(
        val olderPtsUs: Long,
        val newerPtsUs: Long,
        val t: Float,
    )

    private companion object {
        const val CAPACITY = 8
        const val MIN_GAP_US = 1_000L
        const val MAX_GAP_US = 500_000L
    }
}
