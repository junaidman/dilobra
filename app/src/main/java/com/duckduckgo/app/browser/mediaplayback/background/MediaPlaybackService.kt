// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.mediaplayback.background

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import com.duckduckgo.app.browser.BrowserActivity
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.notification.NotificationRegistrar
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat

/**
 * Non-exported foreground service hosting the system media notification for active regular tabs.
 * Stops automatically when the app task is cleared from Recents (`stopWithTask="true"`).
 */
class MediaPlaybackService : Service() {

    private var isForegroundStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = MediaPlaybackController.activeController
        if (controller == null) {
            stopAndRemove()
            return START_NOT_STICKY
        }

        val token = intent?.getStringExtra(EXTRA_TOKEN)
        if (!controller.isValidActionToken(token)) {
            logcat(WARN) { "MediaPlaybackService: rejected intent with invalid action token" }
            if (controller.currentInfo() == null) stopAndRemove()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_UPDATE -> {
                val info = controller.currentInfo()
                if (info == null) {
                    stopAndRemove()
                } else {
                    renderNotification(controller, info)
                }
            }
            ACTION_COMMAND -> {
                val command = MediaPlaybackCommand.fromWireValue(intent.getStringExtra(EXTRA_COMMAND))
                if (command != null) {
                    controller.handleNotificationAction(command)
                }
            }
            else -> {
                if (controller.currentInfo() == null) stopAndRemove()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        MediaPlaybackController.activeController?.stopAndClear()
        stopAndRemove()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isForegroundStarted = false
        super.onDestroy()
    }

    private fun renderNotification(controller: MediaPlaybackController, info: MediaPlaybackInfo) {
        val notification = buildNotification(controller, info)
        if (info.isPlaying) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NotificationRegistrar.NotificationId.MediaPlayback,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                    )
                } else {
                    startForeground(NotificationRegistrar.NotificationId.MediaPlayback, notification)
                }
                isForegroundStarted = true
            } catch (e: Exception) {
                logcat(WARN) { "MediaPlaybackService: startForeground failed: ${e.asLog()}" }
                stopAndRemove()
            }
        } else {
            if (isForegroundStarted) {
                stopForeground(STOP_FOREGROUND_DETACH)
                isForegroundStarted = false
            }
            try {
                getSystemService(NotificationManager::class.java)
                    ?.notify(NotificationRegistrar.NotificationId.MediaPlayback, notification)
            } catch (e: Exception) {
                logcat(WARN) { "MediaPlaybackService: notify failed: ${e.asLog()}" }
            }
        }
    }

    private fun buildNotification(
        controller: MediaPlaybackController,
        info: MediaPlaybackInfo,
    ): Notification {
        val openAppIntent = Intent(this, BrowserActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        // Lock-screen privacy: show generic label while locked, full sanitized metadata once unlocked.
        val publicNotification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.dilobra_media_note_24)
            .setContentTitle(getString(R.string.appName))
            .setContentText(getString(R.string.dilobraMediaPublicText))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .build()

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.dilobra_media_note_24)
            .setContentTitle(info.title)
            .setContentText(info.artist)
            .setContentIntent(contentIntent)
            .setDeleteIntent(commandPendingIntent(controller.actionToken, MediaPlaybackCommand.STOP, REQUEST_DELETE))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setOnlyAlertOnce(true)
            .setOngoing(info.isPlaying)
            .setShowWhen(false)

        val compactIndices = mutableListOf<Int>()
        var actionIndex = 0

        if (info.hasPrev) {
            builder.addAction(
                buildAction(
                    R.drawable.dilobra_media_prev_24,
                    R.string.dilobraMediaPrevious,
                    controller.actionToken,
                    MediaPlaybackCommand.PREVIOUS,
                    REQUEST_PREV,
                ),
            )
            compactIndices.add(actionIndex++)
        }

        val toggleCommand = if (info.isPlaying) MediaPlaybackCommand.PAUSE else MediaPlaybackCommand.PLAY
        val toggleIcon = if (info.isPlaying) R.drawable.dilobra_media_pause_24 else R.drawable.dilobra_media_play_24
        val toggleLabel = if (info.isPlaying) R.string.dilobraMediaPause else R.string.dilobraMediaPlay
        builder.addAction(
            buildAction(toggleIcon, toggleLabel, controller.actionToken, toggleCommand, REQUEST_TOGGLE),
        )
        compactIndices.add(actionIndex++)

        if (info.hasNext) {
            builder.addAction(
                buildAction(
                    R.drawable.dilobra_media_next_24,
                    R.string.dilobraMediaNext,
                    controller.actionToken,
                    MediaPlaybackCommand.NEXT,
                    REQUEST_NEXT,
                ),
            )
            compactIndices.add(actionIndex++)
        }

        builder.addAction(
            buildAction(
                R.drawable.dilobra_media_close_24,
                R.string.dilobraMediaStop,
                controller.actionToken,
                MediaPlaybackCommand.STOP,
                REQUEST_STOP,
            ),
        )
        if (compactIndices.size < 3) {
            compactIndices.add(actionIndex)
        }

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(*compactIndices.take(3).toIntArray())
        controller.currentSessionToken()?.let { mediaStyle.setMediaSession(it) }
        builder.setStyle(mediaStyle)

        return builder.build()
    }

    private fun buildAction(
        iconRes: Int,
        labelRes: Int,
        token: String,
        command: MediaPlaybackCommand,
        requestCode: Int,
    ): Notification.Action = Notification.Action.Builder(
        Icon.createWithResource(this, iconRes),
        getString(labelRes),
        commandPendingIntent(token, command, requestCode),
    ).build()

    private fun commandPendingIntent(
        token: String,
        command: MediaPlaybackCommand,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(this, MediaPlaybackService::class.java).apply {
            action = ACTION_COMMAND
            putExtra(EXTRA_TOKEN, token)
            putExtra(EXTRA_COMMAND, command.wireValue)
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.dilobraMediaChannelName),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.dilobraMediaChannelDescription)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }

    private fun stopAndRemove() {
        if (isForegroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundStarted = false
        } else {
            getSystemService(NotificationManager::class.java)
                ?.cancel(NotificationRegistrar.NotificationId.MediaPlayback)
        }
        stopSelf()
    }

    companion object {
        const val CHANNEL_ID = "dilobra.media.playback"
        const val ACTION_UPDATE = "com.dilobra.app.action.MEDIA_UPDATE"
        const val ACTION_COMMAND = "com.dilobra.app.action.MEDIA_COMMAND"
        const val EXTRA_TOKEN = "media_token"
        const val EXTRA_COMMAND = "media_command"

        private const val REQUEST_OPEN_APP = 10
        private const val REQUEST_PREV = 11
        private const val REQUEST_TOGGLE = 12
        private const val REQUEST_NEXT = 13
        private const val REQUEST_STOP = 14
        private const val REQUEST_DELETE = 15
    }
}
