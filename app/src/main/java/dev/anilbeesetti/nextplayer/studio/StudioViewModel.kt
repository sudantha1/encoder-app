package dev.anilbeesetti.nextplayer.studio

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ConnectionStatus { CONNECTING, ONLINE, OFFLINE }

data class StudioUiState(
    val data: StudioState = StudioState(),
    val connection: ConnectionStatus = ConnectionStatus.CONNECTING,
    val lastError: String? = null,
    val hasLoadedOnce: Boolean = false,
    val serverUrl: String = StudioPrefs.DEFAULT_SERVER,
    val pollMs: Long = StudioPrefs.DEFAULT_POLL_MS,
    val busyAction: String? = null,
)

class StudioViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = StudioPrefs(app)
    private val api = StudioApi { _state.value.serverUrl }

    private val _state = MutableStateFlow(
        StudioUiState(serverUrl = prefs.serverUrl, pollMs = prefs.pollMs),
    )
    val state: StateFlow<StudioUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var pollJob: Job? = null

    @Volatile
    private var fastPollUntilElapsedMs: Long = 0L

    /**
     * Adaptive polling:
     * - Runs ONLY while the activity is started (0 background battery drain).
     * - Polls at [StudioUiState.pollMs] when the cluster is actively encoding, has pending queue jobs,
     *   or right after a user action.
     * - Automatically relaxes to 5 seconds when the cluster is idle on standby, and 6 seconds when offline.
     */
    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                refreshOnce()
                delay(computeNextDelayMs())
            }
        }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun computeNextDelayMs(): Long {
        val current = _state.value
        if (current.connection == ConnectionStatus.OFFLINE) {
            return maxOf(current.pollMs, 6_000L)
        }
        val live = current.data.live
        val hasActiveWork = live.mainRunning ||
            live.activeWorkers > 0 ||
            !live.phase.equals("IDLE", ignoreCase = true) ||
            current.data.queue.any { it.status == "processing" || it.status == "pending" } ||
            SystemClock.elapsedRealtime() < fastPollUntilElapsedMs
        return if (hasActiveWork) current.pollMs else maxOf(current.pollMs, 4_500L)
    }

    private suspend fun refreshOnce() {
        try {
            val data = api.state()
            _state.update { prev ->
                if (prev.data === data && prev.connection == ConnectionStatus.ONLINE && prev.hasLoadedOnce) {
                    prev
                } else {
                    prev.copy(
                        data = data,
                        connection = ConnectionStatus.ONLINE,
                        lastError = null,
                        hasLoadedOnce = true,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            _state.update { prev ->
                if (prev.connection == ConnectionStatus.OFFLINE && prev.lastError == msg) {
                    prev
                } else {
                    prev.copy(
                        connection = ConnectionStatus.OFFLINE,
                        lastError = msg,
                    )
                }
            }
        }
    }

    fun addToQueue(url: String) = action("queue", success = { "Queued: $it" }) {
        api.addToQueue(url.trim())
    }

    fun startCluster() = action("start", success = { "Cluster starting…" }) { api.startCluster() }

    fun stopCluster() = action("stop", success = { "Force stop sent" }) { api.stopCluster() }

    fun wipeTraces() = action("wipe", success = { "Wiping GitHub traces…" }) { api.wipeTraces() }

    fun deleteQueueItem(id: Long) = action("dq$id", success = { "Removed from queue" }) {
        api.deleteQueueItem(id)
    }

    fun deleteVideo(id: Long) = action("dv$id", success = { "Video deleted" }) {
        api.deleteVideo(id)
    }

    fun updateServer(url: String) {
        val clean = url.trim().trimEnd('/').let {
            if (it.startsWith("http://") || it.startsWith("https://")) it else "http://$it"
        }
        prefs.serverUrl = clean
        api.invalidateCache()
        _state.update {
            it.copy(serverUrl = clean, connection = ConnectionStatus.CONNECTING, lastError = null)
        }
        restartPolling()
        _messages.tryEmit("Server saved")
    }

    fun updatePollMs(ms: Long) {
        prefs.pollMs = ms
        _state.update { it.copy(pollMs = ms) }
    }

    private fun restartPolling() {
        if (pollJob != null) {
            stopPolling()
            startPolling()
        }
    }

    private fun <T> action(key: String, success: (T) -> String, block: suspend () -> T) {
        if (_state.value.busyAction == key) return
        viewModelScope.launch {
            fastPollUntilElapsedMs = SystemClock.elapsedRealtime() + 15_000L
            _state.update { it.copy(busyAction = key) }
            try {
                val result = block()
                api.invalidateCache()
                _messages.tryEmit(success(result))
                refreshOnce()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("Failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _state.update { if (it.busyAction == key) it.copy(busyAction = null) else it }
            }
        }
    }
}

class StudioPrefs(context: Context) {
    private val sp = context.getSharedPreferences("encoder_studio", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = sp.getString(KEY_SERVER, DEFAULT_SERVER) ?: DEFAULT_SERVER
        set(value) = sp.edit().putString(KEY_SERVER, value).apply()

    var pollMs: Long
        get() = sp.getLong(KEY_POLL, DEFAULT_POLL_MS)
        set(value) = sp.edit().putLong(KEY_POLL, value).apply()

    companion object {
        const val DEFAULT_SERVER = "http://146.235.21.38:7000"
        const val DEFAULT_POLL_MS = 1500L
        private const val KEY_SERVER = "server_url"
        private const val KEY_POLL = "poll_ms"
    }
}
