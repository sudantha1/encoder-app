package dev.anilbeesetti.nextplayer.studio.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import android.system.Os
import java.io.FileDescriptor
import java.io.IOException
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Low-CPU, battery-optimized multi-threaded download engine (ADM-style):
 * - Sequential / configurable simultaneous queue (`simultaneousDownloads`, default 1).
 * - Parallel HTTP Range connections (`threadsPerDownload`, up to 16) writing directly via POSIX
 *   thread-safe `Os.pwrite` with 128 KB reusable buffers (zero temp-part merge copy!).
 * - Smart dynamic work-stealing: idle fast threads split slow threads' remaining >4 MB ranges.
 * - Throttled 3.3 Hz UI snapshots, 1 Hz notification updates, and 3s disk checkpoints.
 */
class DownloadEngine private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storage = DownloadStorage(appContext)

    private val _settings = MutableStateFlow(storage.loadSettings())
    val settings: StateFlow<DownloadSettings> = _settings.asStateFlow()

    private val _tasks = MutableStateFlow(storage.loadTasks())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private val _events = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<DownloadEvent> = _events.asSharedFlow()

    private val activeRunners = ConcurrentHashMap<String, ActiveRunner>()
    private val scheduleLock = Any()
    private val syncInFlight = AtomicBoolean(false)

    @Volatile
    private var tickerJob: Job? = null

    private val speedWindowLock = Any()
    private var speedWindowStartMs = SystemClock.elapsedRealtime()
    private var speedWindowBytes = 0L

    sealed interface DownloadEvent {
        data class StateChanged(val activeTasks: List<DownloadTask>, val pausedTask: DownloadTask? = null) :
            DownloadEvent
        data class Completed(val task: DownloadTask) : DownloadEvent
        data class Failed(val task: DownloadTask) : DownloadEvent
        data class Canceled(val taskId: String) : DownloadEvent
    }

    init {
        registerNetworkAutoResume()
        syncWithDownloadFolder()
        if (_tasks.value.any { it.status == DownloadStatus.QUEUED }) {
            DownloadService.ensureStarted(appContext)
            scheduleNext()
        }
    }

    /** Adds a download or resumes an existing paused/failed one for the same URL. */
    fun enqueue(url: String, suggestedFilename: String? = null): EnqueueResult {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return EnqueueResult.InvalidUrl

        synchronized(scheduleLock) {
            val existing = _tasks.value.firstOrNull { it.url == cleanUrl }
            if (existing != null) {
                when (existing.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        return EnqueueResult.AlreadyActive(existing)
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        resume(existing.id)
                        return EnqueueResult.Resumed(existing)
                    }
                    DownloadStatus.COMPLETED -> {
                        if (storage.existsOnDisk(existing)) {
                            return EnqueueResult.AlreadyCompleted(existing)
                        }
                        // File was removed outside the app; remove stale record and re-download.
                        updateTasks { list -> list.filterNot { it.id == existing.id } }
                    }
                }
            }

            val name = DownloadStorage.sanitizeFilename(
                suggestedFilename?.takeIf { it.isNotBlank() } ?: extractFilenameFromUrl(cleanUrl),
            )
            val task = DownloadTask(
                id = UUID.randomUUID().toString(),
                url = cleanUrl,
                filename = name,
                status = DownloadStatus.QUEUED,
                displayPath = "${DownloadSettings.DEFAULT_FOLDER_DISPLAY}/$name",
            )
            updateTasks(persist = true) { list -> listOf(task) + list }
            DownloadService.ensureStarted(appContext)
            scheduleNext()
            return EnqueueResult.Enqueued(task)
        }
    }

    fun pause(taskId: String) {
        var pausedSnapshot: DownloadTask? = null
        synchronized(scheduleLock) {
            val runner = activeRunners.remove(taskId)
            if (runner != null) {
                runner.stopReason = StopReason.USER_PAUSE
                runner.cancelNow()
                val segs = runner.snapshotSegments()
                val bytes = runner.currentDownloadedBytes()
                updateTask(taskId, persist = true) {
                    it.copy(
                        status = DownloadStatus.PAUSED,
                        downloadedBytes = if (bytes > 0L) bytes else it.downloadedBytes,
                        segments = if (segs.isNotEmpty()) segs else it.segments,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        interruptedByNetwork = false,
                    ).also { updated -> pausedSnapshot = updated }
                }
            } else {
                updateTask(taskId, persist = true) {
                    if (it.status == DownloadStatus.QUEUED) {
                        it.copy(
                            status = DownloadStatus.PAUSED,
                            speedBytesPerSec = 0L,
                            etaSeconds = -1L,
                            interruptedByNetwork = false,
                        ).also { updated -> pausedSnapshot = updated }
                    } else {
                        it
                    }
                }
            }
            scheduleNext()
        }
        pausedSnapshot?.let { DownloadService.postPausedSnapshot(appContext, it) }
        emitStateChanged(pausedTask = pausedSnapshot)
    }

    fun resume(taskId: String) {
        runCatching {
            androidx.core.app.NotificationManagerCompat.from(appContext)
                .cancel(DownloadService.pausedNotifId(taskId))
        }
        synchronized(scheduleLock) {
            val target = _tasks.value.firstOrNull { it.id == taskId } ?: return
            if (target.status == DownloadStatus.DOWNLOADING || target.status == DownloadStatus.COMPLETED) return
            updateTask(taskId, persist = true) {
                it.copy(
                    status = DownloadStatus.QUEUED,
                    error = "",
                    interruptedByNetwork = false,
                    etaSeconds = -1L,
                )
            }
            DownloadService.ensureStarted(appContext)
            scheduleNext()
        }
        emitStateChanged()
    }

    fun pauseAll() {
        val activeOrQueuedIds = _tasks.value
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            .map { it.id }
        activeOrQueuedIds.forEach { pause(it) }
    }

    fun resumeAll() {
        val pausedOrFailed = _tasks.value
            .filter { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
            .sortedBy { it.createdAtMs }
        pausedOrFailed.forEach { resume(it.id) }
    }

    fun remove(taskId: String, deleteFile: Boolean) {
        runCatching {
            val nm = androidx.core.app.NotificationManagerCompat.from(appContext)
            nm.cancel(DownloadService.pausedNotifId(taskId))
            nm.cancel(DownloadService.doneNotifId(taskId))
        }
        var taskToDelete: DownloadTask? = null
        synchronized(scheduleLock) {
            val runner = activeRunners.remove(taskId)
            if (runner != null) {
                runner.stopReason = StopReason.CANCELED
                runner.cancelNow()
            }
            taskToDelete = _tasks.value.firstOrNull { it.id == taskId }
            updateTasks(persist = true) { list -> list.filterNot { it.id == taskId } }
            scheduleNext()
        }
        val deleted = taskToDelete
        if (deleteFile && deleted != null) {
            scope.launch { storage.deleteTargetFile(deleted) }
        }
        _events.tryEmit(DownloadEvent.Canceled(taskId))
        emitStateChanged()
    }

    fun updateSettings(transform: (DownloadSettings) -> DownloadSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        storage.saveSettings(updated)
        scheduleNext()
    }

    fun taskForUrl(url: String): DownloadTask? = _tasks.value.firstOrNull { it.url == url }

    /**
     * One-shot sync of completed downloads with `/storage/emulated/0/Download/EncoderStudio`.
     * - Detects videos already present in the folder (or copied in externally) and adds them.
     * - Detects renamed files and updates their filename / displayPath / size in place.
     * - Detects deleted files and removes their stale COMPLETED entries from the Downloads tab.
     * Active, queued, paused, and failed tasks are never disturbed.
     */
    fun syncWithDownloadFolder() {
        if (!syncInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                val scannedList = storage.scanDownloadFolder().toMutableList()
                // Also resolve any existing COMPLETED MediaStore URI directly in case of vendor-specific paths.
                val existingSnapshot = _tasks.value
                val knownUris = scannedList.mapTo(HashSet()) { it.contentUri }
                for (task in existingSnapshot) {
                    if (task.status == DownloadStatus.COMPLETED &&
                        task.contentUri.startsWith("content://media/") &&
                        task.contentUri !in knownUris
                    ) {
                        storage.querySingleMediaStoreUri(task.contentUri)?.let { single ->
                            scannedList.add(single)
                            knownUris.add(single.contentUri)
                        }
                    }
                }

                synchronized(scheduleLock) {
                    val current = _tasks.value
                    val activeTasks = current.filter { it.status != DownloadStatus.COMPLETED }
                    val completedTasks = current.filter { it.status == DownloadStatus.COMPLETED }

                    val reservedUris = activeTasks.mapNotNull { it.contentUri.takeIf(String::isNotBlank) }.toSet()
                    val reservedPaths = activeTasks.mapNotNull { it.filePath.takeIf(String::isNotBlank) }.toSet()
                    val reservedNames = activeTasks.map { it.filename.lowercase() }.toSet()

                    val remainingScanned = scannedList.toMutableList()
                    val reconciledCompleted = mutableListOf<DownloadTask>()

                    for (task in completedTasks) {
                        val exactIdx = remainingScanned.indexOfFirst { s ->
                            (task.contentUri.isNotBlank() && s.contentUri == task.contentUri) ||
                                (task.filePath.isNotBlank() && s.filePath == task.filePath)
                        }
                        val matchIdx = if (exactIdx >= 0) {
                            exactIdx
                        } else {
                            remainingScanned.indexOfFirst { s ->
                                s.filename.equals(task.filename, ignoreCase = true)
                            }
                        }

                        if (matchIdx >= 0) {
                            val matched = remainingScanned.removeAt(matchIdx)
                            reconciledCompleted.add(
                                task.copy(
                                    filename = matched.filename,
                                    contentUri = matched.contentUri.ifBlank { task.contentUri },
                                    filePath = matched.filePath.ifBlank { task.filePath },
                                    displayPath = matched.displayPath,
                                    downloadedBytes = matched.sizeBytes,
                                    totalBytes = matched.sizeBytes,
                                ),
                            )
                        }
                        // If not found in the EncoderStudio folder, the file was deleted/moved -> drop it.
                    }

                    // Import any video files present in the folder that are not yet tracked.
                    for (extra in remainingScanned) {
                        val isReserved = extra.contentUri in reservedUris ||
                            (extra.filePath.isNotBlank() && extra.filePath in reservedPaths) ||
                            extra.filename.lowercase() in reservedNames
                        if (isReserved) continue

                        val uniqueKey = extra.contentUri.ifBlank { extra.filePath }
                        reconciledCompleted.add(
                            DownloadTask(
                                id = "folder_${uniqueKey.hashCode().toUInt().toString(16)}",
                                url = uniqueKey,
                                filename = extra.filename,
                                status = DownloadStatus.COMPLETED,
                                downloadedBytes = extra.sizeBytes,
                                totalBytes = extra.sizeBytes,
                                contentUri = extra.contentUri,
                                filePath = extra.filePath,
                                displayPath = extra.displayPath,
                                createdAtMs = extra.modifiedAtMs,
                                completedAtMs = extra.modifiedAtMs,
                            ),
                        )
                    }

                    val next = activeTasks + reconciledCompleted.sortedByDescending { it.completedAtMs }
                    if (next != current) {
                        updateTasks(persist = true) { next }
                    }
                }
            } finally {
                syncInFlight.set(false)
            }
        }
    }

    private fun scheduleNext() {
        synchronized(scheduleLock) {
            val maxParallel = _settings.value.simultaneousDownloads.coerceIn(1, 3)
            while (activeRunners.size < maxParallel) {
                // FIFO smart order: oldest queued job starts first (one-by-one queue).
                val nextTask = _tasks.value
                    .filter { it.status == DownloadStatus.QUEUED && !activeRunners.containsKey(it.id) }
                    .minByOrNull { it.createdAtMs }
                    ?: break

                val runner = ActiveRunner(nextTask.id)
                activeRunners[nextTask.id] = runner
                updateTask(nextTask.id, persist = false) {
                    it.copy(status = DownloadStatus.DOWNLOADING, error = "", speedBytesPerSec = 0L, etaSeconds = -1L)
                }
                runner.job = scope.launch {
                    runDownloadTask(nextTask.id, runner)
                }
            }
            ensureTickerState()
        }
        emitStateChanged()
    }

    private fun ensureTickerState() {
        if (activeRunners.isNotEmpty()) {
            if (tickerJob?.isActive != true) {
                tickerJob = scope.launch { runProgressTicker() }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    /**
     * Single lightweight ticker for ALL active downloads:
     * - Updates UI StateFlow every 300ms (~3.3 Hz).
     * - Emits notification update at most every 1000ms (1 Hz).
     * - Checkpoints byte offsets to disk every 3000ms.
     * Exits immediately when no downloads are active (0% idle CPU/battery).
     */
    private suspend fun runProgressTicker() {
        var lastNotifElapsed = 0L
        var lastSaveElapsed = SystemClock.elapsedRealtime()
        var prevTickElapsed = SystemClock.elapsedRealtime()

        while (coroutineContext.isActive && activeRunners.isNotEmpty()) {
            delay(300L)
            val now = SystemClock.elapsedRealtime()
            val dtSec = ((now - prevTickElapsed).coerceAtLeast(50L)) / 1000.0
            prevTickElapsed = now

            var changed = false
            updateTasks(persist = false) { currentList ->
                currentList.map { task ->
                    val runner = activeRunners[task.id] ?: return@map task
                    if (task.status != DownloadStatus.DOWNLOADING) return@map task
                    val bytes = runner.currentDownloadedBytes()
                    val delta = (bytes - runner.lastSampledBytes).coerceAtLeast(0L)
                    runner.lastSampledBytes = bytes
                    val instantSpeed = (delta / dtSec).toLong()
                    val smoothedSpeed = if (runner.emaSpeedBytesPerSec <= 0L) {
                        instantSpeed
                    } else {
                        (runner.emaSpeedBytesPerSec * 0.65 + instantSpeed * 0.35).toLong()
                    }
                    runner.emaSpeedBytesPerSec = smoothedSpeed
                    val total = runner.totalBytes.get().let { if (it > 0L) it else task.totalBytes }
                    val eta = if (total > 0L && smoothedSpeed > 0L) {
                        ((total - bytes).coerceAtLeast(0L) / smoothedSpeed)
                    } else {
                        -1L
                    }
                    val segSnapshot = runner.snapshotSegments()
                    changed = true
                    task.copy(
                        downloadedBytes = bytes,
                        totalBytes = total,
                        speedBytesPerSec = smoothedSpeed,
                        etaSeconds = eta,
                        segments = segSnapshot,
                    )
                }
            }

            if (changed && now - lastNotifElapsed >= 1_000L) {
                lastNotifElapsed = now
                emitStateChanged()
            }
            if (changed && now - lastSaveElapsed >= 3_000L) {
                lastSaveElapsed = now
                storage.saveTasks(_tasks.value)
            }
        }
    }

    private suspend fun runDownloadTask(taskId: String, runner: ActiveRunner) {
        var opened: OpenedTarget? = null
        try {
            val initialTask = _tasks.value.firstOrNull { it.id == taskId } ?: return
            val cfg = _settings.value

            // Determine whether we can resume existing segments or need to probe the URL.
            val canResumeSegments = initialTask.supportsRange &&
                initialTask.totalBytes > 0L &&
                initialTask.segments.isNotEmpty() &&
                initialTask.downloadedBytes > 0L &&
                storage.existsOnDisk(initialTask)

            val probe: ProbeResult
            val initialSegments: List<SegmentProgress>
            if (canResumeSegments) {
                probe = ProbeResult(
                    totalBytes = initialTask.totalBytes,
                    supportsRange = true,
                    resolvedFilename = initialTask.filename,
                )
                initialSegments = initialTask.segments
            } else {
                probe = probeUrl(initialTask.url, runner)
                val resolvedName = probe.resolvedFilename
                    ?.let(DownloadStorage::sanitizeFilename)
                    ?: initialTask.filename
                if (resolvedName != initialTask.filename) {
                    updateTask(taskId, persist = false) {
                        it.copy(
                            filename = resolvedName,
                            displayPath = "${DownloadSettings.DEFAULT_FOLDER_DISPLAY}/$resolvedName",
                        )
                    }
                }
                initialSegments = if (probe.supportsRange && probe.totalBytes > 0L) {
                    val threadCount = if (cfg.smartDownload && probe.totalBytes < SMALL_FILE_THRESHOLD) {
                        1
                    } else {
                        cfg.threadsPerDownload.coerceIn(1, 16)
                    }
                    buildSegments(probe.totalBytes, threadCount)
                } else {
                    emptyList()
                }
            }

            runner.totalBytes.set(probe.totalBytes)
            val latestTask = _tasks.value.firstOrNull { it.id == taskId } ?: return
            val target = storage.openOrCreateTarget(latestTask, truncate = !canResumeSegments)
            opened = target
            val fd = target.pfd.fileDescriptor

            updateTask(taskId, persist = true) {
                it.copy(
                    totalBytes = probe.totalBytes,
                    supportsRange = probe.supportsRange,
                    contentUri = target.contentUri,
                    filePath = target.filePath,
                    displayPath = target.displayPath,
                    segments = initialSegments,
                )
            }

            if (probe.supportsRange && probe.totalBytes > 0L && initialSegments.isNotEmpty()) {
                runner.initRangeSegments(initialSegments)
                runner.lastSampledBytes = runner.currentDownloadedBytes()
                val maxWorkers = if (cfg.smartDownload && probe.totalBytes < SMALL_FILE_THRESHOLD) {
                    1
                } else {
                    cfg.threadsPerDownload.coerceIn(1, 16)
                }
                downloadMultiThreaded(
                    url = latestTask.url,
                    fd = fd,
                    runner = runner,
                    maxWorkers = maxWorkers,
                    smartSplit = cfg.smartDownload,
                )
            } else {
                runner.lastSampledBytes = 0L
                downloadSingleStream(
                    url = latestTask.url,
                    fd = fd,
                    runner = runner,
                )
            }

            // Ensure all bytes hit storage and finalize MediaStore pending flag.
            runCatching { Os.fsync(fd) }
            target.pfd.close()
            opened = null
            val finalUri = _tasks.value.firstOrNull { it.id == taskId }?.contentUri.orEmpty()
            storage.finalizeTarget(finalUri)

            val finalBytes = if (probe.totalBytes > 0L) probe.totalBytes else runner.currentDownloadedBytes()
            val doneSegments = runner.snapshotSegments()
            var completedTask: DownloadTask? = null
            synchronized(scheduleLock) {
                activeRunners.remove(taskId)
                updateTask(taskId, persist = true) {
                    it.copy(
                        status = DownloadStatus.COMPLETED,
                        downloadedBytes = finalBytes,
                        totalBytes = finalBytes,
                        speedBytesPerSec = 0L,
                        etaSeconds = 0L,
                        segments = doneSegments,
                        interruptedByNetwork = false,
                        error = "",
                        completedAtMs = System.currentTimeMillis(),
                    ).also { done -> completedTask = done }
                }
                scheduleNext()
            }
            completedTask?.let { _events.tryEmit(DownloadEvent.Completed(it)) }
            emitStateChanged()
        } catch (e: CancellationException) {
            // Handled by pause() or remove() if user-triggered.
            if (runner.stopReason == StopReason.NONE) {
                handleFailure(taskId, runner, IOException("Interrupted"))
            }
            throw e
        } catch (e: Throwable) {
            if (runner.stopReason == StopReason.NONE) {
                handleFailure(taskId, runner, e)
            }
        } finally {
            runCatching { opened?.pfd?.close() }
        }
    }

    private fun handleFailure(taskId: String, runner: ActiveRunner, error: Throwable) {
        val segs = runner.snapshotSegments()
        val bytes = runner.currentDownloadedBytes()
        val isNetworkDrop = error is IOException
        var failedTask: DownloadTask? = null
        synchronized(scheduleLock) {
            activeRunners.remove(taskId)
            updateTask(taskId, persist = true) {
                it.copy(
                    status = DownloadStatus.FAILED,
                    downloadedBytes = if (bytes > 0L) bytes else it.downloadedBytes,
                    segments = if (segs.isNotEmpty()) segs else it.segments,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    interruptedByNetwork = isNetworkDrop,
                    error = error.message?.take(140) ?: error.javaClass.simpleName,
                ).also { updated -> failedTask = updated }
            }
            scheduleNext()
        }
        failedTask?.let { _events.tryEmit(DownloadEvent.Failed(it)) }
        emitStateChanged()
    }

    private fun probeUrl(url: String, runner: ActiveRunner): ProbeResult {
        val req = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-0")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val call = client.newCall(req)
        runner.registerCall(call)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) {
                    throw IOException("HTTP ${resp.code}")
                }
                val dispositionName = resp.header("Content-Disposition")?.let(::parseDispositionFilename)
                if (resp.code == 206) {
                    val contentRange = resp.header("Content-Range").orEmpty()
                    // Format: bytes 0-0/123456789
                    val total = contentRange.substringAfterLast('/', "").trim().toLongOrNull() ?: -1L
                    if (total > 0L) {
                        return ProbeResult(totalBytes = total, supportsRange = true, resolvedFilename = dispositionName)
                    }
                }
                val length = resp.header("Content-Length")?.toLongOrNull()
                    ?: resp.body?.contentLength()
                    ?: -1L
                return ProbeResult(totalBytes = length, supportsRange = false, resolvedFilename = dispositionName)
            }
        } finally {
            runner.unregisterCall(call)
        }
    }

    private suspend fun downloadMultiThreaded(
        url: String,
        fd: FileDescriptor,
        runner: ActiveRunner,
        maxWorkers: Int,
        smartSplit: Boolean,
    ) = coroutineScope {
        val workers = (0 until maxWorkers).map {
            async(Dispatchers.IO) {
                val buffer = ByteArray(IO_BUFFER_BYTES)
                while (isActive && runner.stopReason == StopReason.NONE) {
                    val seg = runner.claimOrStealSegment(smartSplit = smartSplit) ?: break
                    downloadRangeSegment(url = url, fd = fd, seg = seg, buffer = buffer, runner = runner)
                }
            }
        }
        workers.awaitAll()
        // Sanity check: ensure every segment finished completely.
        val incomplete = runner.segments.any { it.current.get() <= it.end.get() }
        if (incomplete && runner.stopReason == StopReason.NONE) {
            throw IOException("Incomplete range transfer")
        }
    }

    private suspend fun downloadRangeSegment(
        url: String,
        fd: FileDescriptor,
        seg: ActiveSegment,
        buffer: ByteArray,
        runner: ActiveRunner,
    ) {
        val autoRetryLimit = if (_settings.value.autoResume) 3 else 1
        var attempt = 0
        while (attempt < autoRetryLimit && runner.stopReason == StopReason.NONE) {
            coroutineContext.ensureActive()
            val startOffset = seg.current.get()
            val endOffset = seg.end.get()
            if (startOffset > endOffset) return

            val req = Request.Builder()
                .url(url)
                .header("Range", "bytes=$startOffset-$endOffset")
                .header("Accept-Encoding", "identity")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            val call = client.newCall(req)
            runner.registerCall(call)
            try {
                call.execute().use { resp ->
                    if (resp.code != 206) {
                        throw IOException("Range rejected with HTTP ${resp.code}")
                    }
                    val stream = resp.body?.byteStream() ?: throw IOException("Empty response stream")
                    while (runner.stopReason == StopReason.NONE) {
                        coroutineContext.ensureActive()
                        if (seg.current.get() > seg.end.get()) break
                        val read = stream.read(buffer)
                        if (read == -1) break

                        var writtenNow = 0
                        synchronized(seg.lock) {
                            val cur = seg.current.get()
                            val limit = seg.end.get()
                            if (cur <= limit) {
                                val allowed = minOf(read.toLong(), limit - cur + 1L).toInt()
                                if (allowed > 0) {
                                    writeAllPositional(fd, buffer, allowed, cur)
                                    seg.current.addAndGet(allowed.toLong())
                                    writtenNow = allowed
                                }
                            }
                        }
                        if (writtenNow <= 0) break
                        throttleIfNeeded(writtenNow)
                        if (seg.current.get() > seg.end.get()) break
                    }
                }
                if (seg.current.get() > seg.end.get()) return
                attempt++
                if (attempt < autoRetryLimit) delay(800L * attempt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (runner.stopReason != StopReason.NONE) return
                attempt++
                if (attempt >= autoRetryLimit) throw e
                delay(1_000L * attempt)
            } finally {
                runner.unregisterCall(call)
            }
        }
    }

    private suspend fun downloadSingleStream(
        url: String,
        fd: FileDescriptor,
        runner: ActiveRunner,
    ) {
        val req = Request.Builder()
            .url(url)
            .header("Accept-Encoding", "identity")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val call = client.newCall(req)
        runner.registerCall(call)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val len = resp.body?.contentLength() ?: -1L
                if (len > 0L) runner.totalBytes.set(len)
                val stream = resp.body?.byteStream() ?: throw IOException("Empty response stream")
                val buffer = ByteArray(IO_BUFFER_BYTES)
                var offset = 0L
                while (runner.stopReason == StopReason.NONE) {
                    coroutineContext.ensureActive()
                    val read = stream.read(buffer)
                    if (read == -1) break
                    writeAllPositional(fd, buffer, read, offset)
                    offset += read
                    runner.singleStreamBytes.set(offset)
                    throttleIfNeeded(read)
                }
                runCatching { Os.ftruncate(fd, offset) }
            }
        } finally {
            runner.unregisterCall(call)
        }
    }

    private fun writeAllPositional(fd: FileDescriptor, buffer: ByteArray, length: Int, fileOffset: Long) {
        var remaining = length
        var bufOffset = 0
        var diskOffset = fileOffset
        while (remaining > 0) {
            val written = Os.pwrite(fd, buffer, bufOffset, remaining, diskOffset)
            if (written <= 0) throw IOException("Disk write returned $written")
            bufOffset += written
            diskOffset += written
            remaining -= written
        }
    }

    private suspend fun throttleIfNeeded(bytesJustRead: Int) {
        val kbps = _settings.value.speedLimitKbps
        if (kbps <= 0) return
        val limitPerSec = kbps * 1024L
        var sleepMs = 0L
        synchronized(speedWindowLock) {
            val now = SystemClock.elapsedRealtime()
            val elapsed = now - speedWindowStartMs
            if (elapsed >= 1_000L) {
                speedWindowStartMs = now
                speedWindowBytes = bytesJustRead.toLong()
            } else {
                speedWindowBytes += bytesJustRead
                val targetMs = (speedWindowBytes * 1_000L) / limitPerSec
                if (targetMs > elapsed) {
                    sleepMs = (targetMs - elapsed).coerceAtMost(500L)
                }
            }
        }
        if (sleepMs > 8L) delay(sleepMs)
    }

    private fun registerNetworkAutoResume() {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(
                req,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        if (!_settings.value.autoResume) return
                        val interrupted = _tasks.value.filter {
                            it.interruptedByNetwork &&
                                (it.status == DownloadStatus.FAILED || it.status == DownloadStatus.PAUSED)
                        }
                        interrupted.forEach { resume(it.id) }
                    }
                },
            )
        }
    }

    private fun emitStateChanged(pausedTask: DownloadTask? = null) {
        val active = _tasks.value.filter {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }
        _events.tryEmit(DownloadEvent.StateChanged(activeTasks = active, pausedTask = pausedTask))
    }

    private fun updateTask(id: String, persist: Boolean, transform: (DownloadTask) -> DownloadTask) {
        updateTasks(persist = persist) { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
    }

    private fun updateTasks(persist: Boolean = false, transform: (List<DownloadTask>) -> List<DownloadTask>) {
        val next = transform(_tasks.value)
        _tasks.value = next
        if (persist) {
            storage.saveTasks(next)
        }
    }

    private enum class StopReason { NONE, USER_PAUSE, CANCELED }

    private data class ProbeResult(
        val totalBytes: Long,
        val supportsRange: Boolean,
        val resolvedFilename: String?,
    )

    private class ActiveSegment(
        val start: Long,
        val current: AtomicLong,
        val end: AtomicLong,
        val claimed: AtomicBoolean = AtomicBoolean(false),
    ) {
        val lock = Any()
    }

    private class ActiveRunner(val taskId: String) {
        @Volatile
        var job: Job? = null

        @Volatile
        var stopReason: StopReason = StopReason.NONE

        val totalBytes = AtomicLong(-1L)
        val singleStreamBytes = AtomicLong(0L)
        val segments = CopyOnWriteArrayList<ActiveSegment>()
        private val activeCalls = CopyOnWriteArrayList<Call>()
        private val stealLock = Any()

        @Volatile
        var lastSampledBytes: Long = 0L

        @Volatile
        var emaSpeedBytesPerSec: Long = 0L

        fun initRangeSegments(initial: List<SegmentProgress>) {
            segments.clear()
            initial.forEach { s ->
                val done = s.current > s.end
                segments.add(
                    ActiveSegment(
                        start = s.start,
                        current = AtomicLong(s.current),
                        end = AtomicLong(s.end),
                        claimed = AtomicBoolean(done),
                    ),
                )
            }
        }

        fun claimOrStealSegment(smartSplit: Boolean): ActiveSegment? {
            // 1. Claim any unclaimed incomplete segment first.
            for (seg in segments) {
                if (seg.current.get() <= seg.end.get() && seg.claimed.compareAndSet(false, true)) {
                    return seg
                }
            }
            if (!smartSplit) return null

            // 2. Dynamic ADM Work-Stealing: split the largest remaining active segment (> 4 MB left).
            synchronized(stealLock) {
                val donor = segments
                    .filter { it.end.get() - it.current.get() >= MIN_STEAL_BYTES }
                    .maxByOrNull { it.end.get() - it.current.get() }
                    ?: return null

                synchronized(donor.lock) {
                    val cur = donor.current.get()
                    val oldEnd = donor.end.get()
                    val remaining = oldEnd - cur + 1L
                    if (remaining < MIN_STEAL_BYTES) return null
                    val splitStart = cur + (remaining / 2L)
                    donor.end.set(splitStart - 1L)
                    val stolen = ActiveSegment(
                        start = splitStart,
                        current = AtomicLong(splitStart),
                        end = AtomicLong(oldEnd),
                        claimed = AtomicBoolean(true),
                    )
                    segments.add(stolen)
                    return stolen
                }
            }
        }

        fun currentDownloadedBytes(): Long {
            if (segments.isEmpty()) return singleStreamBytes.get()
            var sum = 0L
            for (seg in segments) {
                val span = (seg.end.get() - seg.start + 1L).coerceAtLeast(0L)
                val done = (seg.current.get() - seg.start).coerceIn(0L, span)
                sum += done
            }
            return sum
        }

        fun snapshotSegments(): List<SegmentProgress> = segments
            .map { SegmentProgress(start = it.start, current = it.current.get(), end = it.end.get()) }
            .sortedBy { it.start }

        fun registerCall(call: Call) {
            activeCalls.add(call)
        }

        fun unregisterCall(call: Call) {
            activeCalls.remove(call)
        }

        fun cancelNow() {
            activeCalls.forEach { runCatching { it.cancel() } }
            activeCalls.clear()
            job?.cancel()
        }
    }

    sealed interface EnqueueResult {
        data class Enqueued(val task: DownloadTask) : EnqueueResult
        data class Resumed(val task: DownloadTask) : EnqueueResult
        data class AlreadyActive(val task: DownloadTask) : EnqueueResult
        data class AlreadyCompleted(val task: DownloadTask) : EnqueueResult
        data object InvalidUrl : EnqueueResult
    }

    companion object {
        private const val IO_BUFFER_BYTES = 128 * 1024 // 128 KB direct chunk buffer
        private const val SMALL_FILE_THRESHOLD = 2L * 1024L * 1024L // 2 MB
        private const val MIN_STEAL_BYTES = 4L * 1024L * 1024L // 4 MB minimum for work-stealing
        private const val USER_AGENT = "EncoderStudio-Downloader/2.0"

        private val client: OkHttpClient by lazy {
            val dispatcher = Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 16
            }
            OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(ConnectionPool(16, 2, TimeUnit.MINUTES))
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }

        @Volatile
        private var instance: DownloadEngine? = null

        fun getInstance(context: Context): DownloadEngine {
            return instance ?: synchronized(this) {
                instance ?: DownloadEngine(context.applicationContext).also { instance = it }
            }
        }

        private fun buildSegments(totalBytes: Long, threads: Int): List<SegmentProgress> {
            val count = threads.coerceAtLeast(1)
            val chunk = totalBytes / count
            return List(count) { i ->
                val start = i * chunk
                val end = if (i == count - 1) totalBytes - 1L else (i + 1) * chunk - 1L
                SegmentProgress(start = start, current = start, end = end)
            }
        }

        private fun decodePercentFully(raw: String): String {
            var current = raw
            repeat(2) {
                if (!current.contains('%')) return current
                val next = runCatching { URLDecoder.decode(current, "UTF-8") }.getOrDefault(current)
                if (next == current) return current
                current = next
            }
            return current
        }

        private fun parseDispositionFilename(header: String): String? {
            val match = Regex("filename\\*?=['\"]?(?:UTF-8'')?([^'\";]+)", RegexOption.IGNORE_CASE)
                .find(header)
                ?.groupValues
                ?.getOrNull(1)
                ?.trim()
            return match?.let(::decodePercentFully)
        }

        private fun extractFilenameFromUrl(url: String): String {
            val withoutQuery = url.substringBefore('?').substringBefore('#')
            val rawLast = withoutQuery.substringAfterLast('/', "").trim()
            val decoded = decodePercentFully(rawLast)
            return decoded.ifBlank { "Video_${System.currentTimeMillis()}.mp4" }
        }
    }
}
