package dev.anilbeesetti.nextplayer.studio.download

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dev.anilbeesetti.nextplayer.R
import dev.anilbeesetti.nextplayer.feature.player.PlayerActivity
import dev.anilbeesetti.nextplayer.studio.StudioActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps active downloads alive when the user switches apps,
 * syncs live percentage + speed + ETA + Pause/Resume/Cancel buttons in the notification shade,
 * and stops itself immediately when no downloads are active (zero idle battery drain).
 */
class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: DownloadEngine
    private var collectorJob: Job? = null
    private var isInForeground = false

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
        engine = DownloadEngine.getInstance(applicationContext)
        collectorJob = serviceScope.launch {
            engine.events.collect { event ->
                when (event) {
                    is DownloadEngine.DownloadEvent.StateChanged -> {
                        handleStateChanged(event.activeTasks, event.pausedTask)
                    }
                    is DownloadEngine.DownloadEvent.Completed -> {
                        postCompletedNotification(event.task)
                    }
                    is DownloadEngine.DownloadEvent.Failed -> {
                        postFailedNotification(event.task)
                    }
                    is DownloadEngine.DownloadEvent.Canceled -> {
                        cancelNotification(pausedNotifId(event.taskId))
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val taskId = intent?.getStringExtra(EXTRA_TASK_ID)
        when (action) {
            ACTION_PAUSE -> if (taskId != null) engine.pause(taskId)
            ACTION_RESUME -> if (taskId != null) {
                cancelNotification(pausedNotifId(taskId))
                engine.resume(taskId)
            }
            ACTION_CANCEL -> if (taskId != null) {
                cancelNotification(pausedNotifId(taskId))
                engine.remove(taskId, deleteFile = true)
            }
            else -> {
                val active = engine.tasks.value.filter {
                    it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
                }
                handleStateChanged(active, pausedTask = null)
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        engine.pauseAll()
        detachForeground()
        stopSelf(startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        collectorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun handleStateChanged(activeTasks: List<DownloadTask>, pausedTask: DownloadTask?) {
        // Post or update the paused notification immediately so the user gets a Resume button right in the shade.
        if (pausedTask != null && pausedTask.status == DownloadStatus.PAUSED) {
            postPausedNotification(pausedTask)
        }

        val primary = activeTasks.firstOrNull { it.status == DownloadStatus.DOWNLOADING }
            ?: activeTasks.firstOrNull()

        if (primary == null) {
            detachForeground()
            cancelNotification(NOTIF_ID_ACTIVE)
            stopSelf()
            return
        }

        // Remove any lingering paused notification for a task that is now active again.
        cancelNotification(pausedNotifId(primary.id))
        val queuedExtra = (activeTasks.size - 1).coerceAtLeast(0)
        val notification = buildActiveNotification(primary, queuedExtra)

        if (!isInForeground) {
            val started = runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID_ACTIVE,
                    notification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    } else {
                        0
                    },
                )
                true
            }.getOrDefault(false)
            isInForeground = started
            if (!started) {
                notifyIfPermitted(NOTIF_ID_ACTIVE, notification)
            }
        } else {
            notifyIfPermitted(NOTIF_ID_ACTIVE, notification)
        }
    }

    private fun detachForeground() {
        if (isInForeground) {
            runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
            isInForeground = false
        }
    }

    private fun buildActiveNotification(task: DownloadTask, extraQueued: Int): Notification {
        val titleSuffix = if (extraQueued > 0) " (+$extraQueued queued)" else ""
        val statusLine = if (task.status == DownloadStatus.QUEUED) {
            "Queued • Waiting for slot…"
        } else {
            "${task.progressPercentText} • ${task.speedText} • ${task.etaText}"
        }
        val subLine = task.sizeProgressText
        val indeterminate = task.totalBytes <= 0L || task.status == DownloadStatus.QUEUED
        val progressPermille = (task.progressFraction * 1000f).toInt().coerceIn(0, 1000)

        return NotificationCompat.Builder(this, CHANNEL_ACTIVE)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(task.filename + titleSuffix)
            .setContentText(statusLine)
            .setSubText(subLine)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(1000, progressPermille, indeterminate)
            .setContentIntent(openDownloadsPendingIntent())
            .addAction(
                android.R.drawable.ic_media_pause,
                "Pause",
                serviceActionPendingIntent(ACTION_PAUSE, task.id, reqOffset = 1),
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                serviceActionPendingIntent(ACTION_CANCEL, task.id, reqOffset = 2),
            )
            .build()
    }

    private fun postPausedNotification(task: DownloadTask) {
        postPausedSnapshot(this, task)
    }

    private fun postCompletedNotification(task: DownloadTask) {
        cancelNotification(pausedNotifId(task.id))
        val builder = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_download_done)
            .setContentTitle(task.filename)
            .setContentText("Download complete • ${formatBytes(task.totalBytes.coerceAtLeast(task.downloadedBytes))}")
            .setAutoCancel(true)
            .setContentIntent(openDownloadsPendingIntent())

        if (task.contentUri.isNotBlank()) {
            val uri = task.contentUri.toUri()
            runCatching {
                grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val playIntent = Intent(this, PlayerActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                setDataAndType(uri, "video/*")
                putExtra("title", task.filename)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val playPi = PendingIntent.getActivity(
                this,
                task.id.hashCode() xor 0x51A7,
                playIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(android.R.drawable.ic_media_play, "Play video", playPi)
        }
        notifyIfPermitted(doneNotifId(task.id), builder.build())
    }

    private fun postFailedNotification(task: DownloadTask) {
        val notification = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(task.filename)
            .setContentText("Download paused (${task.error.ifBlank { "Network error" }})")
            .setAutoCancel(true)
            .setContentIntent(openDownloadsPendingIntent())
            .addAction(
                android.R.drawable.ic_media_play,
                "Retry",
                serviceActionPendingIntent(ACTION_RESUME, task.id, reqOffset = 5),
            )
            .build()
        notifyIfPermitted(pausedNotifId(task.id), notification)
    }

    private fun openDownloadsPendingIntent(): PendingIntent {
        val intent = Intent(this, StudioActivity::class.java).apply {
            putExtra(StudioActivity.EXTRA_OPEN_TAB, StudioActivity.TAB_DOWNLOADS)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            this,
            REQ_OPEN_DOWNLOADS,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun serviceActionPendingIntent(action: String, taskId: String, reqOffset: Int): PendingIntent {
        val intent = Intent(this, DownloadService::class.java).apply {
            this.action = action
            putExtra(EXTRA_TASK_ID, taskId)
        }
        return PendingIntent.getService(
            this,
            (taskId.hashCode() * 31) + reqOffset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notifyIfPermitted(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching { NotificationManagerCompat.from(this).notify(id, notification) }
    }

    private fun cancelNotification(id: Int) {
        runCatching { NotificationManagerCompat.from(this).cancel(id) }
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val activeChannel = NotificationChannel(
            CHANNEL_ACTIVE,
            "Active Downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Live progress, ETA, and Pause/Resume controls for active video downloads"
            setShowBadge(false)
        }
        val doneChannel = NotificationChannel(
            CHANNEL_DONE,
            "Completed Downloads",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Alerts when a video finishes downloading"
        }
        nm.createNotificationChannel(activeChannel)
        nm.createNotificationChannel(doneChannel)
    }

    companion object {
        private const val CHANNEL_ACTIVE = "encoder_downloads_active"
        private const val CHANNEL_DONE = "encoder_downloads_done"
        private const val NOTIF_ID_ACTIVE = 30_001
        private const val REQ_OPEN_DOWNLOADS = 30_010

        const val ACTION_SYNC = "com.sudantha.encoderstudio.download.SYNC"
        const val ACTION_PAUSE = "com.sudantha.encoderstudio.download.PAUSE"
        const val ACTION_RESUME = "com.sudantha.encoderstudio.download.RESUME"
        const val ACTION_CANCEL = "com.sudantha.encoderstudio.download.CANCEL"
        const val EXTRA_TASK_ID = "task_id"

        internal fun pausedNotifId(taskId: String): Int = 40_000 + (taskId.hashCode() and 0x7FFF)

        internal fun doneNotifId(taskId: String): Int = 80_000 + (taskId.hashCode() and 0x7FFF)

        internal fun postPausedSnapshot(context: Context, task: DownloadTask) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ACTIVE,
                        "Active Downloads",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply { setShowBadge(false) },
                )
            }
            val openPi = PendingIntent.getActivity(
                context,
                REQ_OPEN_DOWNLOADS,
                Intent(context, StudioActivity::class.java).apply {
                    putExtra(StudioActivity.EXTRA_OPEN_TAB, StudioActivity.TAB_DOWNLOADS)
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val resumePi = PendingIntent.getService(
                context,
                (task.id.hashCode() * 31) + 3,
                Intent(context, DownloadService::class.java).apply {
                    action = ACTION_RESUME
                    putExtra(EXTRA_TASK_ID, task.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val cancelPi = PendingIntent.getService(
                context,
                (task.id.hashCode() * 31) + 4,
                Intent(context, DownloadService::class.java).apply {
                    action = ACTION_CANCEL
                    putExtra(EXTRA_TASK_ID, task.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ACTIVE)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle(task.filename)
                .setContentText("Paused • ${task.progressPercentText} (${task.sizeProgressText})")
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setProgress(1000, (task.progressFraction * 1000f).toInt().coerceIn(0, 1000), false)
                .setContentIntent(openPi)
                .addAction(android.R.drawable.ic_media_play, "Resume", resumePi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPi)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(pausedNotifId(task.id), notification)
            }
        }

        fun ensureStarted(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply { action = ACTION_SYNC }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure {
                runCatching { context.startService(intent) }
            }
        }
    }
}
