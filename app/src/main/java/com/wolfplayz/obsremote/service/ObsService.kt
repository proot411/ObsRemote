package com.wolfplayz.obsremote.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.wolfplayz.obsremote.ObsApp
import com.wolfplayz.obsremote.R
import com.wolfplayz.obsremote.data.model.ConnStatus
import com.wolfplayz.obsremote.data.model.ObsAlert
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.ui.MainActivity
import com.wolfplayz.obsremote.widget.ObsWidget
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the OBS connection alive, shows the persistent
 * status notification, raises alerts (stream/recording stopped, connection lost)
 * and pushes state to the home screen widget.
 */
class ObsService : LifecycleService() {

    private var stateJob: Job? = null
    private var alertJob: Job? = null
    private var settingsJob: Job? = null
    private var lastNotificationKey: String? = null

    @Volatile
    private var notifyOutputStop = true

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverything()
                return START_NOT_STICKY
            }

            else -> {
                // Any other action must enter the foreground promptly
                // (startForegroundService was used to start us).
                startAsForeground()
                when (intent?.action) {
                    ACTION_TOGGLE_RECORD -> ObsApp.repository.externalToggleRecord()
                    ACTION_TOGGLE_STREAM -> ObsApp.repository.externalToggleStream()
                }
            }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        createChannels()
        val initial = ObsApp.repository.state.value
        startForeground(NOTIF_ID, buildStatusNotification(initial))

        stateJob?.cancel()
        stateJob = lifecycleScope.launch {
            var lastKey: String? = null
            ObsApp.repository.state.collect { state ->
                val key = notificationKey(state)
                if (key != lastKey) {
                    lastKey = key
                    notifyQuietly(buildStatusNotification(state))
                    updateWidget()
                }
            }
        }

        alertJob?.cancel()
        alertJob = lifecycleScope.launch {
            ObsApp.repository.alerts.collect { alert -> handleAlert(alert) }
        }

        settingsJob?.cancel()
        settingsJob = lifecycleScope.launch {
            ObsApp.settings.notifyOutputStop.collect { notifyOutputStop = it }
        }
    }

    private fun handleAlert(alert: ObsAlert) {
        if (!notifyOutputStop &&
            (alert is ObsAlert.RecordStopped || alert is ObsAlert.StreamStopped)
        ) {
            return
        }
        val notification = when (alert) {
            is ObsAlert.RecordStopped -> NotificationCompat.Builder(this, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Recording stopped")
                .setContentText(alert.path ?: "Recording has ended")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()

            is ObsAlert.StreamStopped -> NotificationCompat.Builder(this, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Stream stopped")
                .setContentText("The OBS stream output has ended")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()

            is ObsAlert.ConnectionLost -> NotificationCompat.Builder(this, CHANNEL_STATUS)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("OBS connection lost")
                .setContentText("Trying to reconnect…")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()

            is ObsAlert.ConnectionRestored -> NotificationCompat.Builder(this, CHANNEL_STATUS)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Reconnected to OBS")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()

            else -> return
        }
        notifyQuietly(notification)
    }

    private fun buildStatusNotification(state: ObsState): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val (title, text) = when {
            state.status == ConnStatus.CONNECTED && state.record.active ->
                "Recording" to (if (state.record.paused) "Paused" else "In progress")

            state.status == ConnStatus.CONNECTED && state.stream.active ->
                "Streaming" to "Live on ${state.host}"

            state.status == ConnStatus.CONNECTED ->
                "Connected to OBS" to state.host

            state.status == ConnStatus.CONNECTING ->
                "Connecting to OBS" to (state.error ?: state.host)

            else -> "OBS Remote" to "Disconnected"
        }

        val stopIntent = Intent(this, ObsService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(state.status == ConnStatus.CONNECTED || state.status == ConnStatus.CONNECTING)
            .addAction(0, "Disconnect", stopPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .build()
    }

    private fun notificationKey(state: ObsState): String =
        "${state.status}|${state.record.active}|${state.record.paused}|" +
            "${state.stream.active}|${state.vcam.active}|${state.replay.active}|${state.host}"

    private fun notifyQuietly(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            !shouldShowRequestPermissionRationaleCheck()
        ) {
            // Still attempt; on 33+ without permission this silently no-ops.
        }
        NotificationManagerCompat.from(this).notify(NOTIF_ID, notification)
    }

    private fun shouldShowRequestPermissionRationaleCheck(): Boolean = true

    private fun updateWidget() {
        lifecycleScope.launch {
            runCatching { ObsWidget().updateAll(this@ObsService) }
        }
    }

    private fun stopEverything() {
        stateJob?.cancel(); stateJob = null
        alertJob?.cancel(); alertJob = null
        lifecycleScope.launch { runCatching { ObsWidget().updateAll(this@ObsService) } }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stateJob?.cancel()
        alertJob?.cancel()
        super.onDestroy()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_STATUS,
                    "Connection status",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERTS,
                    "Stream & recording alerts",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    enableVibration(true)
                },
            )
        }
    }

    companion object {
        const val ACTION_START = "com.wolfplayz.obsremote.START"
        const val ACTION_STOP = "com.wolfplayz.obsremote.STOP"
        const val ACTION_TOGGLE_RECORD = "com.wolfplayz.obsremote.TOGGLE_RECORD"
        const val ACTION_TOGGLE_STREAM = "com.wolfplayz.obsremote.TOGGLE_STREAM"
        private const val NOTIF_ID = 4455
        private const val CHANNEL_STATUS = "obs_status"
        private const val CHANNEL_ALERTS = "obs_alerts"
    }
}
