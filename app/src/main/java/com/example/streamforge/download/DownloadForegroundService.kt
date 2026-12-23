package com.example.streamforge.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.R

/**
 * Keeps active downloads alive in the background with a live progress notification,
 * automatically stopping itself once all queued/active downloads finish or pause.
 */
class DownloadForegroundService : Service() {

    companion object {
        private const val NOTIFICATION_ID = 4401
        private const val ACTION_SYNC = "com.example.alonetube.action.SYNC_DOWNLOAD_SERVICE"
        private const val EXTRA_ACTIVE_COUNT = "active_count"
        private const val EXTRA_PROGRESS_PERCENT = "progress_percent"
        private const val EXTRA_TITLE = "title"

        fun sync(
            context: Context,
            activeCount: Int,
            progressPercent: Int,
            title: String,
        ) {
            val appCtx = context.applicationContext
            if (activeCount <= 0) {
                runCatching { appCtx.stopService(Intent(appCtx, DownloadForegroundService::class.java)) }
                return
            }
            val intent = Intent(appCtx, DownloadForegroundService::class.java).apply {
                action = ACTION_SYNC
                putExtra(EXTRA_ACTIVE_COUNT, activeCount)
                putExtra(EXTRA_PROGRESS_PERCENT, progressPercent)
                putExtra(EXTRA_TITLE, title)
            }
            runCatching { ContextCompat.startForegroundService(appCtx, intent) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val activeCount = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 0) ?: 0
        if (activeCount <= 0) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val progress = (intent?.getIntExtra(EXTRA_PROGRESS_PERCENT, -1) ?: -1).coerceIn(-1, 100)
        val rawTitle = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        val contentTitle = if (activeCount == 1 && rawTitle.isNotBlank()) {
            rawTitle
        } else {
            "Downloading $activeCount item${if (activeCount == 1) "" else "s"}"
        }
        val contentText = if (progress >= 0) "$progress% complete" else "Preparing download…"

        val notification = NotificationCompat.Builder(this, DownloadManager.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, progress.coerceAtLeast(0), progress < 0)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        }.onFailure {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(DownloadManager.CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    DownloadManager.CHANNEL_ID,
                    getString(R.string.notification_channel_downloads),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.notification_channel_downloads_desc)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }
}
