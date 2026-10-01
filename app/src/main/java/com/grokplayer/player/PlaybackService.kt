package com.grokplayer.player

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.media3.session.MediaStyleNotificationHelper
import com.grokplayer.MainActivity
import com.grokplayer.R

class PlaybackService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForeground must run for every startForegroundService call, even one
        // that is no longer wanted, or the system kills the app for not calling it.
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                PlaybackContract.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(PlaybackContract.NOTIFICATION_ID, notification)
        }
        ActivePlayback.serviceRunning = true
        if (!ActivePlayback.backgroundWanted) {
            // The user came back before this start was delivered.
            stopSelf(startId)
            return START_NOT_STICKY
        }
        ActivePlayback.refreshNotification = { postUpdate() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ActivePlayback.refreshNotification = null
        ActivePlayback.serviceRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun postUpdate() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(PlaybackContract.NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val title = ActivePlayback.title.ifBlank { getString(R.string.player_notification_title) }
        val playing = ActivePlayback.playing
        val text = getString(
            if (playing) R.string.player_notification_playing else R.string.player_notification_paused,
        )
        val open = PendingIntent.getActivity(
            this,
            REQUEST_CONTENT,
            Intent(this, MainActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, PlaybackContract.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_play)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(if (ActivePlayback.protectTitle) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setPublicVersion(NotificationCompat.Builder(this, PlaybackContract.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_play)
                .setContentTitle(getString(R.string.player_notification_title))
                .setContentText(text)
                .build())
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(
                android.R.drawable.ic_media_previous,
                getString(R.string.player_notification_prev),
                action(PlaybackContract.ACTION_PREV, REQUEST_PREV),
            )
        if (playing) {
            builder.addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.player_notification_pause),
                action(PlaybackContract.ACTION_PAUSE, REQUEST_PAUSE),
            )
        } else {
            builder.addAction(
                android.R.drawable.ic_media_play,
                getString(R.string.player_notification_play),
                action(PlaybackContract.ACTION_PLAY, REQUEST_PLAY),
            )
        }
        builder.addAction(
            android.R.drawable.ic_media_next,
            getString(R.string.player_notification_next),
            action(PlaybackContract.ACTION_NEXT, REQUEST_NEXT),
        )
        builder.addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.player_notification_stop),
            action(PlaybackContract.ACTION_STOP, REQUEST_STOP),
        )
        // MediaStyle ties the notification to the session: lock screen, quick
        // settings media card, Bluetooth/headset buttons and Wear all route there.
        ActivePlayback.session?.let { session ->
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2),
            )
        }
        return builder.build()
    }

    private fun action(action: String, request: Int): PendingIntent {
        val intent = Intent(this, PlayerActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            this,
            request,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val REQUEST_CONTENT = 10
        const val REQUEST_PLAY = 11
        const val REQUEST_PAUSE = 12
        const val REQUEST_PREV = 13
        const val REQUEST_NEXT = 14
        const val REQUEST_STOP = 15
    }
}

