package com.grokplayer.interp.algo

/**
 * Full-search 8x8 block match. Search order is the tie-break order so the
 * sad >= bestSad early-out keeps the preferred vector on equal SAD.
 * mv is frame0(p) -> frame1(p + mv), in luma pixels, after a lower median.
 */
class CpuMotionEstimator {
    fun estimate(luma0: ByteArray, luma1: ByteArray, width: Int, height: Int): MotionField {
        val blocksX = if (width > 0) width / BLOCK else 0
        val blocksY = if (height > 0) height / BLOCK else 0
        if (blocksX == 0 || blocksY == 0) {
            return MotionField(0, 0, BLOCK, IntArray(0), IntArray(0))
        }
        val count = blocksX * blocksY
        val rawX = IntArray(count)
        val rawY = IntArray(count)
        for (by in 0 until blocksY) {
            val oy = by * BLOCK
            for (bx in 0 until blocksX) {
                val ox = bx * BLOCK
                var bestSad = Int.MAX_VALUE
                var bestDx = 0
                var bestDy = 0
                for (s in SEARCH_DX.indices) {
                    val dx = SEARCH_DX[s]
                    val dy = SEARCH_DY[s]
                    var sad = 0
                    var reject = false
                    for (j in 0 until BLOCK) {
                        val y0 = oy + j
                        val y1 = y0 + dy
                        val row0 = y0 * width
                        val yIn = y1 >= 0 && y1 < height
                        val row1 = if (yIn) y1 * width else 0
                        for (i in 0 until BLOCK) {
                            val s0 = luma0[row0 + ox + i].toInt() and 0xFF
                            val x1 = ox + i + dx
                            val add = if (!yIn || x1 < 0 || x1 >= width) {
                                PENALTY
                            } else {
                                val s1 = luma1[row1 + x1].toInt() and 0xFF
                                val d = s0 - s1
                                if (d < 0) -d else d
                            }
                            sad += add
                            if (sad >= bestSad) {
                                reject = true
                                break
                            }
                        }
                        if (reject) break
                    }
                    if (!reject && sad < bestSad) {
                        bestSad = sad
                        bestDx = dx
                        bestDy = dy
                    }
                }
                val index = by * blocksX + bx
                rawX[index] = bestDx
                rawY[index] = bestDy
            }
        }
        val mvX = IntArray(count)
        val mvY = IntArray(count)
        smooth(rawX, blocksX, blocksY, mvX)
        smooth(rawY, blocksX, blocksY, mvY)
        return MotionField(blocksX, blocksY, BLOCK, mvX, mvY)
    }

    private fun smooth(src: IntArray, blocksX: Int, blocksY: Int, dst: IntArray) {
        val samples = IntArray(5)
        for (by in 0 until blocksY) {
            for (bx in 0 until blocksX) {
                var n = 0
                samples[n++] = src[by * blocksX + bx]
                if (by > 0) samples[n++] = src[(by - 1) * blocksX + bx]
                if (by + 1 < blocksY) samples[n++] = src[(by + 1) * blocksX + bx]
                if (bx > 0) samples[n++] = src[by * blocksX + (bx - 1)]
                if (bx + 1 < blocksX) samples[n++] = src[by * blocksX + (bx + 1)]
                for (i in 1 until n) {
                    val key = samples[i]
                    var j = i - 1
                    while (j >= 0 && samples[j] > key) {
                        samples[j + 1] = samples[j]
                        j--
                    }
                    samples[j + 1] = key
                }
                dst[by * blocksX + bx] = samples[(n - 1) / 2]
            }
        }
    }

    private companion object {
        const val BLOCK = 8
        const val RADIUS = 4
        const val PENALTY = 255

        val SEARCH_DX: IntArray
        val SEARCH_DY: IntArray

        init {
            val offsets = ArrayList<Pair<Int, Int>>(81)
            for (dy in -RADIUS..RADIUS) {
                for (dx in -RADIUS..RADIUS) {
                    offsets.add(dx to dy)
                }
            }
            offsets.sortWith(
                compareBy(
                    { it.first * it.first + it.second * it.second },
                    { it.second },
                    { it.first },
                ),
            )
            SEARCH_DX = IntArray(offsets.size) { offsets[it].first }
            SEARCH_DY = IntArray(offsets.size) { offsets[it].second }
        }
    }
}
