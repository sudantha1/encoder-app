package dev.anilbeesetti.nextplayer.studio

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.AnticipateInterpolator
import android.view.animation.PathInterpolator
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.BuildConfig
import dev.anilbeesetti.nextplayer.MainActivity
import dev.anilbeesetti.nextplayer.feature.player.PlayerActivity
import dev.anilbeesetti.nextplayer.studio.download.DownloadEngine
import dev.anilbeesetti.nextplayer.studio.download.DownloadStatus
import dev.anilbeesetti.nextplayer.studio.download.DownloadTask
import dev.anilbeesetti.nextplayer.studio.download.formatBytes
import dev.anilbeesetti.nextplayer.studio.recent.RecentHistoryStore
import dev.anilbeesetti.nextplayer.studio.recent.RecentVideoItem
import dev.anilbeesetti.nextplayer.studio.ui.StudioActions
import dev.anilbeesetti.nextplayer.studio.ui.StudioApp
import dev.anilbeesetti.nextplayer.studio.ui.StudioTab
import dev.anilbeesetti.nextplayer.studio.ui.StudioTheme
import java.util.Locale

/**
 * Launcher activity: Encoder Studio dashboard, in-built ADM-style downloader, and 7-day Recent history.
 * Video playback (online streams and offline downloads) uses Next Player's [PlayerActivity].
 */
class StudioActivity : ComponentActivity() {

    private val viewModel: StudioViewModel by viewModels()
    private lateinit var downloadEngine: DownloadEngine
    private lateinit var recentStore: RecentHistoryStore

    private var requestedTab by mutableStateOf<Int?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Engine runs either way; granting enables live progress & Pause/Resume shade notifications. */ }

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            downloadEngine.syncWithDownloadFolder()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeTabExtra(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        downloadEngine = DownloadEngine.getInstance(applicationContext)
        recentStore = RecentHistoryStore.getInstance(applicationContext)
        if (savedInstanceState == null) {
            consumeTabExtra(intent)
            downloadEngine.syncWithDownloadFolder()
            recentStore.pruneExpired()
            requestMediaSyncPermissionOnceIfNeeded()
        }

        splash.setOnExitAnimationListener { provider ->
            val icon: View? = runCatching { provider.iconView }.getOrNull()
            val root: View = provider.view
            val ease = PathInterpolator(0.2f, 0f, 0f, 1f)
            AnimatorSet().apply {
                val anims = buildList {
                    if (icon != null) {
                        add(
                            ObjectAnimator.ofFloat(icon, View.SCALE_X, 1f, 1.32f, 0.0f).apply {
                                interpolator = AnticipateInterpolator(1.15f)
                            },
                        )
                        add(
                            ObjectAnimator.ofFloat(icon, View.SCALE_Y, 1f, 1.32f, 0.0f).apply {
                                interpolator = AnticipateInterpolator(1.15f)
                            },
                        )
                    }
                    add(
                        ObjectAnimator.ofFloat(root, View.ALPHA, 1f, 0f).apply {
                            interpolator = ease
                        },
                    )
                }
                playTogether(anims)
                duration = 340L
                doOnEnd { provider.remove() }
                start()
            }
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        setContent {
            StudioTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                val downloadTasks by downloadEngine.tasks.collectAsStateWithLifecycle()
                val downloadSettings by downloadEngine.settings.collectAsStateWithLifecycle()
                val recentItems by recentStore.items.collectAsStateWithLifecycle()

                val actions = remember {
                    StudioActions(
                        onAddUrl = viewModel::addToQueue,
                        onStart = viewModel::startCluster,
                        onStop = viewModel::stopCluster,
                        onWipe = viewModel::wipeTraces,
                        onDeleteQueue = viewModel::deleteQueueItem,
                        onPlayRemoteOrDownloaded = ::playVideoOrOffline,
                        onCopy = ::copyLink,
                        onEnqueueDownload = ::enqueueVideoDownload,
                        onAddDirectDownload = ::enqueueDirectUrlDownload,
                        onPauseDownload = downloadEngine::pause,
                        onResumeDownload = downloadEngine::resume,
                        onPauseAllDownloads = downloadEngine::pauseAll,
                        onResumeAllDownloads = downloadEngine::resumeAll,
                        onRemoveDownload = downloadEngine::remove,
                        onPlayDownloadedTask = ::playDownloadedTask,
                        onPlayRecentItem = ::playRecentItem,
                        onRemoveRecentItem = recentStore::remove,
                        onClearRecentHistory = recentStore::clearAll,
                        onUpdateDownloadSettings = downloadEngine::updateSettings,
                        onDeleteVideo = { viewModel.deleteVideo(it.id) },
                        onSaveServer = viewModel::updateServer,
                        onPollChange = viewModel::updatePollMs,
                        onOpenPlayerSettings = { openNextPlayer(openSettings = true) },
                        onOpenLocalLibrary = { openNextPlayer(openSettings = false) },
                    )
                }
                StudioApp(
                    state = state,
                    downloadTasks = downloadTasks,
                    downloadSettings = downloadSettings,
                    recentItems = recentItems,
                    requestedTab = requestedTab,
                    onConsumedRequestedTab = { requestedTab = null },
                    messages = viewModel.messages,
                    versionName = BuildConfig.VERSION_NAME,
                    actions = actions,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        recentStore.pruneExpired()
        viewModel.startPolling()
    }

    override fun onStop() {
        viewModel.stopPolling()
        super.onStop()
    }

    private fun consumeTabExtra(intent: Intent?) {
        if (intent?.hasExtra(EXTRA_OPEN_TAB) == true) {
            requestedTab = intent.getIntExtra(EXTRA_OPEN_TAB, StudioTab.DASHBOARD.ordinal)
            intent.removeExtra(EXTRA_OPEN_TAB)
        }
    }

    private fun ensureNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    private fun requestMediaSyncPermissionOnceIfNeeded() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) return
        val sp = getSharedPreferences("encoder_studio", Context.MODE_PRIVATE)
        if (sp.getBoolean("asked_media_sync_perm", false)) return
        sp.edit().putBoolean("asked_media_sync_perm", true).apply()
        runCatching { mediaPermissionLauncher.launch(perm) }
    }

    private fun playVideoOrOffline(video: VideoItem, downloadTask: DownloadTask?) {
        val sizeLabel = if (video.outSizeMb > 0) String.format(Locale.US, "%.1f MB", video.outSizeMb) else ""
        if (downloadTask?.status == DownloadStatus.COMPLETED && downloadTask.contentUri.isNotBlank()) {
            recentStore.recordPlay(
                filename = downloadTask.filename,
                playUri = downloadTask.contentUri,
                remoteUrl = video.streamUrl,
                isOffline = true,
                sizeText = sizeLabel.ifBlank { formatBytes(downloadTask.totalBytes) },
            )
            playUriInNextPlayer(
                uri = downloadTask.contentUri.toUri(),
                title = downloadTask.filename,
                grantReadPermission = true,
            )
        } else {
            recentStore.recordPlay(
                filename = video.filename,
                playUri = video.streamUrl,
                remoteUrl = video.streamUrl,
                isOffline = false,
                sizeText = sizeLabel,
            )
            playUriInNextPlayer(
                uri = video.streamUrl.toUri(),
                title = video.filename,
                grantReadPermission = false,
            )
        }
    }

    private fun playDownloadedTask(task: DownloadTask) {
        if (task.contentUri.isBlank()) {
            Toast.makeText(this, "File not found on storage", Toast.LENGTH_SHORT).show()
            return
        }
        val remote = if (task.url.startsWith("http://") || task.url.startsWith("https://")) task.url else ""
        recentStore.recordPlay(
            filename = task.filename,
            playUri = task.contentUri,
            remoteUrl = remote,
            isOffline = true,
            sizeText = formatBytes(task.totalBytes.coerceAtLeast(task.downloadedBytes)),
        )
        playUriInNextPlayer(
            uri = task.contentUri.toUri(),
            title = task.filename,
            grantReadPermission = true,
        )
    }

    private fun playRecentItem(item: RecentVideoItem) {
        val localReadable = item.isOffline && item.playUri.startsWith("content://") && runCatching {
            contentResolver.openFileDescriptor(item.playUri.toUri(), "r")?.use { true } ?: false
        }.getOrDefault(false)

        val targetUri: String
        val grantRead: Boolean
        val playingOffline: Boolean
        if (localReadable) {
            targetUri = item.playUri
            grantRead = true
            playingOffline = true
        } else if (item.remoteUrl.startsWith("http://") || item.remoteUrl.startsWith("https://")) {
            targetUri = item.remoteUrl
            grantRead = false
            playingOffline = false
        } else if (!item.isOffline && item.playUri.isNotBlank()) {
            targetUri = item.playUri
            grantRead = false
            playingOffline = false
        } else {
            Toast.makeText(this, "File no longer exists on storage", Toast.LENGTH_SHORT).show()
            recentStore.remove(item.id)
            return
        }

        recentStore.recordPlay(
            filename = item.filename,
            playUri = targetUri,
            remoteUrl = item.remoteUrl,
            isOffline = playingOffline,
            sizeText = item.sizeText,
        )
        playUriInNextPlayer(
            uri = targetUri.toUri(),
            title = item.filename,
            grantReadPermission = grantRead,
        )
    }

    private fun playUriInNextPlayer(uri: Uri, title: String, grantReadPermission: Boolean) {
        if (grantReadPermission) {
            runCatching {
                grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val intent = Intent(this, PlayerActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            setDataAndType(uri, "video/*")
            putExtra("title", title)
            if (grantReadPermission) {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        startActivity(intent)
    }

    private fun enqueueVideoDownload(video: VideoItem) {
        ensureNotificationPermissionIfNeeded()
        when (downloadEngine.enqueue(url = video.streamUrl, suggestedFilename = video.filename)) {
            is DownloadEngine.EnqueueResult.Enqueued -> {
                Toast.makeText(this, "Added to in-built downloader", Toast.LENGTH_SHORT).show()
                requestedTab = StudioTab.DOWNLOADS.ordinal
            }
            is DownloadEngine.EnqueueResult.Resumed -> {
                Toast.makeText(this, "Download resumed", Toast.LENGTH_SHORT).show()
                requestedTab = StudioTab.DOWNLOADS.ordinal
            }
            is DownloadEngine.EnqueueResult.AlreadyActive -> {
                requestedTab = StudioTab.DOWNLOADS.ordinal
            }
            is DownloadEngine.EnqueueResult.AlreadyCompleted -> {
                Toast.makeText(this, "Already downloaded — ready to play offline!", Toast.LENGTH_SHORT).show()
                requestedTab = StudioTab.DOWNLOADS.ordinal
            }
            DownloadEngine.EnqueueResult.InvalidUrl -> {
                Toast.makeText(this, "Invalid video URL", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun enqueueDirectUrlDownload(url: String) {
        ensureNotificationPermissionIfNeeded()
        when (val res = downloadEngine.enqueue(url = url)) {
            is DownloadEngine.EnqueueResult.Enqueued -> {
                Toast.makeText(this, "Queued: ${res.task.filename}", Toast.LENGTH_SHORT).show()
            }
            is DownloadEngine.EnqueueResult.Resumed -> {
                Toast.makeText(this, "Resumed: ${res.task.filename}", Toast.LENGTH_SHORT).show()
            }
            is DownloadEngine.EnqueueResult.AlreadyActive -> {
                Toast.makeText(this, "Already downloading", Toast.LENGTH_SHORT).show()
            }
            is DownloadEngine.EnqueueResult.AlreadyCompleted -> {
                Toast.makeText(this, "Already completed", Toast.LENGTH_SHORT).show()
            }
            DownloadEngine.EnqueueResult.InvalidUrl -> {
                Toast.makeText(this, "Please paste a valid URL", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openNextPlayer(openSettings: Boolean) {
        val intent = Intent(this, MainActivity::class.java).apply {
            if (openSettings) putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
        }
        startActivity(intent)
    }

    private fun copyLink(video: VideoItem) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(video.filename, video.streamUrl))
        Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_OPEN_TAB = "encoder_studio.open_tab"
        val TAB_DOWNLOADS: Int = StudioTab.DOWNLOADS.ordinal
    }
}
