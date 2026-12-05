package com.grokplayer.ui.player

import android.content.pm.ActivityInfo
import com.grokplayer.domain.OrientationLock
import org.junit.Assert.assertEquals
import org.junit.Test

class ResolveOrientationTest {
    @Test
    fun video_wideFrame_locksSensorLandscape() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            resolveOrientation(OrientationLock.VIDEO, 1920, 1080),
        )
    }

    @Test
    fun video_tallFrame_locksSensorPortrait() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            resolveOrientation(OrientationLock.VIDEO, 1080, 1920),
        )
    }

    @Test
    fun video_sizeUnknown_fallsBackToSensor() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR, resolveOrientation(OrientationLock.VIDEO, 0, 0))
    }
}
