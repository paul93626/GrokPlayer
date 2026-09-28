package com.grokplayer.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class PlayerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val controls = ActivePlayback.controls
        when (intent.action) {
            PlaybackContract.ACTION_PLAY -> controls?.play()
            PlaybackContract.ACTION_PAUSE -> controls?.pause()
            PlaybackContract.ACTION_NEXT -> controls?.next()
            PlaybackContract.ACTION_PREV -> controls?.previous()
            PlaybackContract.ACTION_STOP -> {
                controls?.stop()
                ActivePlayback.backgroundWanted = false
                context.stopService(Intent(context, PlaybackService::class.java))
            }
        }
    }
}
