package com.github.avbox.osc.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.github.avbox.osc.R
import com.github.avbox.osc.ui.DownloadManageActivity
import com.github.avbox.osc.util.AppContextHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 应用内缓存前台服务：常驻进度通知 + 每集完成通知。
 */
class DownloadService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastNotifyTime = 0L
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_PAUSE_ALL -> {
                    DownloadTaskManager.pauseAll()
                    updateNotification(buildNotification("已暂停", "点击通知栏继续按钮可恢复下载", 0, false))
                }
                ACTION_RESUME_ALL -> {
                    DownloadTaskManager.resumeAll()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val progress = NotificationChannel(CHANNEL_PROGRESS, "下载进度", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(progress)
            val done = NotificationChannel(CHANNEL_DONE, "下载完成提醒", NotificationManager.IMPORTANCE_DEFAULT)
            nm.createNotificationChannel(done)
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_PAUSE_ALL)
            addAction(ACTION_RESUME_ALL)
        }
        ContextCompat.registerReceiver(this, actionReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AVBox:download").apply {
            setReferenceCounted(false)
        }
        val wm = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "AVBox:downloadWifi").apply {
            setReferenceCounted(false)
        }
        serviceScope.launch {
            DownloadTaskManager.events.collect { event ->
                onDownloadEvent(event)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = if (DownloadTaskManager.isPausedAll()) {
            buildNotification("已暂停", "下载已全部暂停,点击继续可恢复", 0, false)
        } else {
            buildNotification("正在下载视频", "正在准备下载任务…", 0, true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(FOREGROUND_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(FOREGROUND_ID, notification)
        }
        if (wakeLock?.isHeld == false) wakeLock?.acquire(6 * 60 * 60 * 1000L)
        if (wifiLock?.isHeld == false) wifiLock?.acquire()
        if (!DownloadTaskManager.hasActiveTasks()) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun onDownloadEvent(event: DownloadTaskManager.DownloadEvent) {
        when (event) {
            is DownloadTaskManager.DownloadEvent.Done -> {
                notifyDone(event)
            }
            is DownloadTaskManager.DownloadEvent.TasksChanged -> {
                if (!DownloadTaskManager.hasActiveTasks()) {
                    stopSelf()
                }
            }
            is DownloadTaskManager.DownloadEvent.Merging -> {
                val title = event.title.ifEmpty { "正在下载视频" }
                updateNotification(buildNotification(title, "正在合成视频…", 0, true))
            }
            is DownloadTaskManager.DownloadEvent.Progress -> {
                val now = System.currentTimeMillis()
                if (now - lastNotifyTime < 800L) return
                lastNotifyTime = now
                val running = DownloadTaskManager.getRunningEpisodeIds()
                val title = when {
                    running.size > 1 -> "正在下载 (${running.size}个任务并发)"
                    event.title.isNotEmpty() -> event.title
                    else -> "正在下载视频"
                }
                val p = event.progress
                val text = buildProgressText(p)
                val percent = percentOf(p)
                updateNotification(buildNotification(title, text, percent, true))
            }
        }
    }

    private fun buildProgressText(p: DownloadTaskManager.DownloadProgress): String {
        val parts = ArrayList<String>(2)
        when {
            p.segmentsDone >= 0 && p.segmentsTotal > 0 ->
                parts.add("已下载 ${p.segmentsDone}/${p.segmentsTotal} 个分片")
            p.totalBytes > 0 ->
                parts.add("${DownloadStorage.formatSize(p.downloadedBytes)} / ${DownloadStorage.formatSize(p.totalBytes)}")
            p.downloadedBytes > 0 ->
                parts.add("已下载 ${DownloadStorage.formatSize(p.downloadedBytes)}")
        }
        if (p.speedBytes > 0) {
            parts.add("${DownloadStorage.formatSize(p.speedBytes)}/s")
        }
        return if (parts.isEmpty()) "正在下载…" else parts.joinToString(" · ")
    }

    private fun percentOf(p: DownloadTaskManager.DownloadProgress): Int {
        if (p.segmentsDone >= 0 && p.segmentsTotal > 0) {
            return (p.segmentsDone * 100L / p.segmentsTotal).toInt().coerceIn(0, 100)
        }
        if (p.totalBytes > 0) {
            return (p.downloadedBytes * 100L / p.totalBytes).toInt().coerceIn(0, 100)
        }
        return 0
    }

    private fun buildNotification(title: String, text: String, percent: Int, withPauseAction: Boolean): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_lucide_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent())
        if (percent > 0) {
            builder.setProgress(100, percent, false)
        } else {
            builder.setProgress(0, 0, true)
        }
        if (withPauseAction) {
            builder.addAction(0, "暂停全部", actionIntent(ACTION_PAUSE_ALL, 1))
        } else {
            builder.addAction(0, "继续", actionIntent(ACTION_RESUME_ALL, 2))
        }
        return builder.build()
    }

    private fun notifyDone(event: DownloadTaskManager.DownloadEvent.Done) {
        try {
            val builder = NotificationCompat.Builder(this, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_lucide_download)
                .setContentTitle("下载完成")
                .setContentText("${event.title.ifEmpty { "视频" }} 已保存到本地")
                .setAutoCancel(true)
                .setContentIntent(contentIntent())
            NotificationManagerCompat.from(this).notify(200 + event.episodeId, builder.build())
        } catch (_: Throwable) {
        }
    }

    private fun updateNotification(notification: Notification) {
        try {
            NotificationManagerCompat.from(this).notify(FOREGROUND_ID, notification)
        } catch (_: Throwable) {
        }
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(this, DownloadManageActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(this, 10, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(action).setPackage(packageName)
        return PendingIntent.getBroadcast(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    override fun onDestroy() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Throwable) {
        }
        serviceScope.cancel()
        try {
            unregisterReceiver(actionReceiver)
        } catch (_: Throwable) {
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_PAUSE_ALL = "com.github.avbox.osc.download.ACTION_PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.github.avbox.osc.download.ACTION_RESUME_ALL"
        private const val CHANNEL_PROGRESS = "download_progress"
        private const val CHANNEL_DONE = "download_done"
        private const val FOREGROUND_ID = 100

        @JvmStatic
        fun start() {
            try {
                val ctx = AppContextHolder.context() ?: return
                ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
            } catch (th: Throwable) {
                th.printStackTrace()
            }
        }

        @JvmStatic
        fun stop() {
            try {
                val ctx = AppContextHolder.context() ?: return
                ctx.stopService(Intent(ctx, DownloadService::class.java))
            } catch (_: Throwable) {
            }
        }
    }
}
