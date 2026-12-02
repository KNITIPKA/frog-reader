package com.example.frogreader.data.update

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.model.GitHubUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

internal const val EXTRA_OPEN_UPDATES = "open_updates"

internal class UpdateDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager get() = getSystemService(NotificationManager::class.java)
    private var downloading = false

    override fun onBind(intent: Intent?): IBinder? = null

    // githubRelease and debug declare foregroundServiceType="dataSync"; F-Droid release omits and never starts this service.
    @SuppressLint("ForegroundServiceType")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (downloading) return START_NOT_STICKY
        val updates = (application as FrogReaderApp).githubUpdates
        if (updates == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ensureChannels()
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                downloadNotification(version = null, downloadedBytes = 0L, totalBytes = 0L),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } catch (_: RuntimeException) {
            updates.downloadServiceUnavailable()
            stopSelf()
            return START_NOT_STICKY
        }

        downloading = true
        scope.launch {
            try {
                updates.downloadInService(
                    onProgress = { offer, bytes ->
                        notifySafely(
                            NOTIFICATION_ID,
                            downloadNotification(offer.title, bytes, offer.size),
                        )
                    },
                    onReadyInBackground = { offer ->
                        postReadyNotification(offer)
                    },
                )
            } finally {
                downloading = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        scope.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannels() {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                getString(R.string.updates_notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        manager.createNotificationChannel(
            NotificationChannel(
                READY_CHANNEL,
                getString(R.string.updates_notification_ready_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
    }

    private fun downloadNotification(
        version: String?,
        downloadedBytes: Long,
        totalBytes: Long,
    ): Notification {
        val percent = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
        val title = if (version != null) {
            getString(R.string.updates_notification_downloading_title, version)
        } else {
            getString(R.string.updates_downloading)
        }
        val contentText = if (totalBytes > 0L) {
            getString(
                R.string.updates_notification_downloading_progress,
                percent,
                formatUpdateNotificationBytes(downloadedBytes),
                formatUpdateNotificationBytes(totalBytes),
            )
        } else {
            version
        }
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(contentText)
            .setProgress(100, percent, version == null || totalBytes <= 0L || percent >= 100)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openUpdatesPendingIntent(REQUEST_OPEN_DOWNLOAD))
            .build()
    }

    private fun postReadyNotification(offer: GitHubUpdate) {
        val notification = Notification.Builder(this, READY_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(getString(R.string.updates_notification_ready_title))
            .setContentText(getString(R.string.updates_notification_ready_body, offer.title))
            .setAutoCancel(true)
            .setContentIntent(openUpdatesPendingIntent(REQUEST_OPEN_READY))
            .build()
        notifySafely(READY_NOTIFICATION_ID, notification)
    }

    @SuppressLint("NotificationPermission")
    private fun notifySafely(id: Int, notification: Notification) {
        if (manager.areNotificationsEnabled()) {
            runCatching { manager.notify(id, notification) }
        }
    }

    private fun openUpdatesPendingIntent(requestCode: Int): PendingIntent {
        val intent = Intent().apply {
            setClassName(packageName, MAIN_ACTIVITY_CLASS)
            action = Intent.ACTION_MAIN
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATES, true)
        }
        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal companion object {
        private const val MAIN_ACTIVITY_CLASS = "com.example.frogreader.MainActivity"
        private const val CHANNEL = "frogreader_update_download"
        private const val READY_CHANNEL = "frogreader_update_ready"
        private const val NOTIFICATION_ID = 281
        private const val READY_NOTIFICATION_ID = 282
        private const val REQUEST_OPEN_DOWNLOAD = 2810
        private const val REQUEST_OPEN_READY = 2820

        fun cancelReadyNotification(context: Context) {
            runCatching {
                context.getSystemService(NotificationManager::class.java)?.cancel(READY_NOTIFICATION_ID)
            }
        }
    }
}

internal fun formatUpdateNotificationBytes(bytes: Long): String {
    val safeBytes = bytes.coerceAtLeast(0L)
    if (safeBytes < 1_000L) return "$safeBytes B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = safeBytes.toDouble()
    var unit = 0
    while (value >= 999.5 && unit < units.lastIndex) {
        value /= 1_000.0
        unit++
    }
    val pattern = when {
        unit == 1 -> "%.0f %s"
        value >= 99.95 -> "%.0f %s"
        else -> "%.1f %s"
    }
    return String.format(Locale.ENGLISH, pattern, value, units[unit])
}
