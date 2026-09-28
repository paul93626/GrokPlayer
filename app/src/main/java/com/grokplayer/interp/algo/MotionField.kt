package com.grokplayer.interp.algo

data class MotionField(
    val blocksX: Int,
    val blocksY: Int,
    val blockSize: Int,
    val mvX: IntArray,
    val mvY: IntArray,
)
