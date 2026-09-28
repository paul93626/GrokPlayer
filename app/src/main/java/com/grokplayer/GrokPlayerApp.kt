package com.grokplayer

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.grokplayer.player.PlaybackContract

class GrokPlayerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // minSdk is 26, so notification channels always exist.
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            PlaybackContract.CHANNEL_ID,
            "Playback",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "GrokPlayer background playback"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }
}
