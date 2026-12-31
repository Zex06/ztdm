package com.zex.ztdm.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.zex.ztdm.MainActivity
import com.zex.ztdm.ZtdmApp
import com.zex.ztdm.data.DownloadStatus
import com.zex.ztdm.data.DownloadTask
import com.zex.ztdm.data.FormatUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        observeDownloads()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_ALL -> {
                serviceScope.launch { (application as ZtdmApp).engine.pauseAll() }
                return START_NOT_STICKY
            }
        }
        val initial = buildNotification(emptyList())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initial,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, initial)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeDownloads() {
        val app = application as ZtdmApp
        serviceScope.launch {
            app.tasksFlow.collectLatest { tasks ->
                val active = tasks.filter {
                    it.status in setOf(
                        DownloadStatus.PROBING,
                        DownloadStatus.DOWNLOADING,
                        DownloadStatus.MERGING,
                        DownloadStatus.QUEUED
                    )
                }
                if (active.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else if (app.settingsStore.settings.value.notificationsEnabled) {
                    val manager = getSystemService(NotificationManager::class.java)
                    manager?.notify(NOTIFICATION_ID, buildNotification(active))
                }
            }
        }
    }

    private fun buildNotification(active: List<DownloadTask>): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseAllIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadForegroundService::class.java).setAction(ACTION_PAUSE_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val totalSpeed = active.sumOf { it.speedBytesPerSec }
        val title = when (active.size) {
            0 -> "ZTDM active"
            1 -> active.first().filename
            else -> "${active.size} active downloads"
        }
        val text = if (active.isEmpty()) {
            "Preparing download queue"
        } else {
            val lead = active.first()
            val progressText = if (lead.totalBytes > 0) "${(lead.progressFraction * 100).toInt()}%" else "Downloading"
            "$progressText · ${FormatUtils.formatSpeed(totalSpeed)}"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(0, "Pause all", pauseAllIntent)

        if (active.size == 1 && active.first().totalBytes > 0) {
            builder.setProgress(100, (active.first().progressFraction * 100).toInt(), false)
        } else {
            builder.setProgress(0, 0, active.isNotEmpty())
        }
        return builder.build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Active downloads",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows progress and pause controls for active ZTDM transfers"
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "ztdm_active_downloads"
        const val NOTIFICATION_ID = 7101
        const val ACTION_PAUSE_ALL = "com.zex.ztdm.action.PAUSE_ALL"

        fun ensureStarted(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
