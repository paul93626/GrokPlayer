package com.grokplayer.player

import com.grokplayer.domain.AspectMode
import org.junit.Assert.assertEquals
import org.junit.Test

class AspectLayoutTest {
    @Test
    fun fitSameAspect_fillsTheView() {
        val place = AspectLayout.place(1920, 1080, 1920, 1080, AspectMode.FIT)
        assertEquals(0, place.viewportX)
        assertEquals(0, place.viewportY)
        assertEquals(1920, place.viewportW)
        assertEquals(1080, place.viewportH)
        assertEquals(0f, place.cropU0)
        assertEquals(1f, place.cropU1)
    }

    @Test
    fun fitWideVideo_letterboxesVertically() {
        val place = AspectLayout.place(1920, 1080, 1920, 800, AspectMode.FIT)
        assertEquals(1920, place.viewportW)
        assertEquals(800, place.viewportH)
        assertEquals(140, place.viewportY)
    }

    @Test
    fun cropSameSize_doesNotCrop() {
        val place = AspectLayout.place(1920, 1080, 1920, 1080, AspectMode.CROP)
        assertEquals(0f, place.cropU0, 0.001f)
        assertEquals(1f, place.cropU1, 0.001f)
        assertEquals(1920, place.viewportW)
    }

    @Test
    fun cropWiderVideo_cropsSides() {
        val place = AspectLayout.place(1920, 1080, 1920, 800, AspectMode.CROP)
        assertEquals(1920, place.viewportW)
        assertEquals(1080, place.viewportH)
        assertEquals(true, place.cropU0 > 0.05f)
        assertEquals(0f, place.cropV0, 0.02f)
    }

    @Test
    fun stretch_usesTheFullView() {
        val place = AspectLayout.place(1000, 500, 100, 200, AspectMode.STRETCH)
        assertEquals(1000, place.viewportW)
        assertEquals(500, place.viewportH)
        assertEquals(0f, place.cropU0)
        assertEquals(1f, place.cropV1)
    }

    @Test
    fun ratio16x9_fitsThatFrame() {
        val place = AspectLayout.place(1000, 1000, 100, 100, AspectMode.RATIO_16_9)
        assertEquals(1000, place.viewportW)
        assertEquals(563, place.viewportH)
    }
}
