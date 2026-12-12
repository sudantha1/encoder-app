package dev.anilbeesetti.nextplayer.studio

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.animation.AnticipateInterpolator
import android.view.animation.PathInterpolator
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.animation.doOnEnd
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.BuildConfig
import dev.anilbeesetti.nextplayer.MainActivity
import dev.anilbeesetti.nextplayer.feature.player.PlayerActivity
import dev.anilbeesetti.nextplayer.studio.ui.StudioActions
import dev.anilbeesetti.nextplayer.studio.ui.StudioApp
import dev.anilbeesetti.nextplayer.studio.ui.StudioTheme

/**
 * Launcher activity: Encoder Studio dashboard. Playback is delegated to Next Player's
 * [PlayerActivity] (Media3 ExoPlayer + FFmpeg extension core), so every player option and
 * setting from Next Player is available unchanged.
 */
class StudioActivity : ComponentActivity() {

    private val viewModel: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)

        splash.setOnExitAnimationListener { provider ->
            val icon: View? = runCatching { provider.iconView }.getOrNull()
            val root: View = provider.view
            val ease = PathInterpolator(0.2f, 0f, 0f, 1f)
            AnimatorSet().apply {
                val anims = buildList {
                    if (icon != null) {
                        add(
                            ObjectAnimator.ofFloat(icon, View.SCALE_X, 1f, 1.35f, 0.0f).apply {
                                interpolator = AnticipateInterpolator(1.2f)
                            },
                        )
                        add(
                            ObjectAnimator.ofFloat(icon, View.SCALE_Y, 1f, 1.35f, 0.0f).apply {
                                interpolator = AnticipateInterpolator(1.2f)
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
                duration = 420L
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
                val actions = remember {
                    StudioActions(
                        onAddUrl = viewModel::addToQueue,
                        onStart = viewModel::startCluster,
                        onStop = viewModel::stopCluster,
                        onWipe = viewModel::wipeTraces,
                        onDeleteQueue = viewModel::deleteQueueItem,
                        onPlay = ::playVideo,
                        onCopy = ::copyLink,
                        onDownload = ::download,
                        onDeleteVideo = { viewModel.deleteVideo(it.id) },
                        onSaveServer = viewModel::updateServer,
                        onPollChange = viewModel::updatePollMs,
                        onOpenPlayerSettings = { openNextPlayer(openSettings = true) },
                        onOpenLocalLibrary = { openNextPlayer(openSettings = false) },
                    )
                }
                StudioApp(
                    state = state,
                    messages = viewModel.messages,
                    versionName = BuildConfig.VERSION_NAME,
                    actions = actions,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.startPolling()
    }

    override fun onStop() {
        viewModel.stopPolling()
        super.onStop()
    }

    /** Hands the stream to the built-in Next Player engine. */
    private fun playVideo(video: VideoItem) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            setDataAndType(video.streamUrl.toUri(), "video/mp4")
            putExtra("title", video.filename)
        }
        startActivity(intent)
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

    private fun download(video: VideoItem) {
        try {
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val name = video.filename.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val request = DownloadManager.Request(video.streamUrl.toUri())
                .setTitle(name)
                .setDescription("Encoder Studio")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            dm.enqueue(request)
            Toast.makeText(this, "Downloading $name", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, video.streamUrl.toUri()))
            }.onFailure {
                Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}
