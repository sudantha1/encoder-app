package dev.anilbeesetti.nextplayer.studio.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal data class OpenedTarget(
    val pfd: ParcelFileDescriptor,
    val contentUri: String,
    val filePath: String,
    val displayPath: String,
)

/**
 * Handles zero-copy target file descriptors in `/storage/emulated/0/Download/EncoderStudio`
 * (via MediaStore on Android 10+ or direct File on Android 7–9, with automatic fallback
 * to app external storage) and atomic JSON persistence of tasks & ADM settings.
 */
internal class DownloadStorage(private val context: Context) {

    private val stateFile = File(context.filesDir, "encoder_downloads_v1.json")
    private val tempStateFile = File(context.filesDir, "encoder_downloads_v1.json.tmp")
    private val prefs = context.getSharedPreferences("encoder_downloader_prefs", Context.MODE_PRIVATE)

    fun loadSettings(): DownloadSettings = DownloadSettings(
        simultaneousDownloads = prefs.getInt("simultaneous", 1).coerceIn(1, 3),
        threadsPerDownload = prefs.getInt("threads", 6).coerceIn(1, 16),
        speedLimitKbps = prefs.getInt("speed_kbps", 0).coerceAtLeast(0),
        smartDownload = prefs.getBoolean("smart_download", true),
        autoResume = prefs.getBoolean("auto_resume", true),
    )

    fun saveSettings(settings: DownloadSettings) {
        prefs.edit()
            .putInt("simultaneous", settings.simultaneousDownloads.coerceIn(1, 3))
            .putInt("threads", settings.threadsPerDownload.coerceIn(1, 16))
            .putInt("speed_kbps", settings.speedLimitKbps.coerceAtLeast(0))
            .putBoolean("smart_download", settings.smartDownload)
            .putBoolean("auto_resume", settings.autoResume)
            .apply()
    }

    @Synchronized
    fun loadTasks(): List<DownloadTask> {
        val file = when {
            stateFile.exists() -> stateFile
            tempStateFile.exists() -> tempStateFile
            else -> return emptyList()
        }
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rawStatus = runCatching {
                        DownloadStatus.valueOf(o.optString("status", "PAUSED"))
                    }.getOrDefault(DownloadStatus.PAUSED)
                    // Any task that was DOWNLOADING when the process died becomes PAUSED (or auto-resumable).
                    val restoredStatus = if (rawStatus == DownloadStatus.DOWNLOADING) {
                        DownloadStatus.PAUSED
                    } else {
                        rawStatus
                    }
                    val segArr = o.optJSONArray("segments") ?: JSONArray()
                    val segments = List(segArr.length()) { s ->
                        val so = segArr.getJSONObject(s)
                        SegmentProgress(
                            start = so.optLong("start", 0L),
                            current = so.optLong("current", 0L),
                            end = so.optLong("end", -1L),
                        )
                    }
                    add(
                        DownloadTask(
                            id = o.optString("id"),
                            url = o.optString("url"),
                            filename = o.optString("filename"),
                            status = restoredStatus,
                            downloadedBytes = o.optLong("downloadedBytes", 0L),
                            totalBytes = o.optLong("totalBytes", -1L),
                            segments = segments,
                            contentUri = o.optString("contentUri", ""),
                            filePath = o.optString("filePath", ""),
                            displayPath = o.optString(
                                "displayPath",
                                "${DownloadSettings.DEFAULT_FOLDER_DISPLAY}/${o.optString("filename")}",
                            ),
                            supportsRange = o.optBoolean("supportsRange", false),
                            interruptedByNetwork = o.optBoolean("interruptedByNetwork", false) ||
                                rawStatus == DownloadStatus.DOWNLOADING,
                            error = o.optString("error", ""),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                            completedAtMs = o.optLong("completedAtMs", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveTasks(tasks: List<DownloadTask>) {
        runCatching {
            val arr = JSONArray()
            tasks.forEach { t ->
                val segArr = JSONArray()
                t.segments.forEach { seg ->
                    segArr.put(
                        JSONObject()
                            .put("start", seg.start)
                            .put("current", seg.current)
                            .put("end", seg.end),
                    )
                }
                arr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("url", t.url)
                        .put("filename", t.filename)
                        .put("status", t.status.name)
                        .put("downloadedBytes", t.downloadedBytes)
                        .put("totalBytes", t.totalBytes)
                        .put("segments", segArr)
                        .put("contentUri", t.contentUri)
                        .put("filePath", t.filePath)
                        .put("displayPath", t.displayPath)
                        .put("supportsRange", t.supportsRange)
                        .put("interruptedByNetwork", t.interruptedByNetwork)
                        .put("error", t.error)
                        .put("createdAtMs", t.createdAtMs)
                        .put("completedAtMs", t.completedAtMs),
                )
            }
            tempStateFile.writeText(arr.toString())
            if (!tempStateFile.renameTo(stateFile)) {
                stateFile.writeText(arr.toString())
                tempStateFile.delete()
            }
        }
    }

    /** Opens an existing partial target for resume, or creates a fresh target in Downloads/EncoderStudio. */
    fun openOrCreateTarget(task: DownloadTask, truncate: Boolean): OpenedTarget {
        val safeName = sanitizeFilename(task.filename)
        if (!truncate) {
            // Try reopening existing target without truncating already-downloaded segments.
            if (task.filePath.isNotBlank()) {
                val f = File(task.filePath)
                if (f.exists()) {
                    val pfd = ParcelFileDescriptor.open(
                        f,
                        ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE,
                    )
                    return OpenedTarget(
                        pfd = pfd,
                        contentUri = fileToPlayableUri(f).toString(),
                        filePath = f.absolutePath,
                        displayPath = task.displayPath.ifBlank { f.absolutePath },
                    )
                }
            }
            if (task.contentUri.startsWith("content://")) {
                val existingUri = task.contentUri.toUri()
                val reopened = runCatching {
                    context.contentResolver.openFileDescriptor(existingUri, "rw")
                }.getOrNull()
                if (reopened != null) {
                    return OpenedTarget(
                        pfd = reopened,
                        contentUri = existingUri.toString(),
                        filePath = "",
                        displayPath = task.displayPath.ifBlank {
                            "${DownloadSettings.DEFAULT_FOLDER_DISPLAY}/$safeName"
                        },
                    )
                }
            }
        } else {
            deleteTargetFile(task)
        }

        // Create new target in /storage/emulated/0/Download/EncoderStudio on API 29+ via MediaStore.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mediaTarget = runCatching {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, guessMimeType(safeName))
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOWNLOADS}/${DownloadSettings.SUBFOLDER}",
                    )
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore insert returned null")
                val pfd = resolver.openFileDescriptor(uri, "rw")
                    ?: error("openFileDescriptor returned null")
                OpenedTarget(
                    pfd = pfd,
                    contentUri = uri.toString(),
                    filePath = "",
                    displayPath = "${DownloadSettings.DEFAULT_FOLDER_DISPLAY}/$safeName",
                )
            }.getOrNull()
            if (mediaTarget != null) return mediaTarget
        }

        // Direct File target (API 24-28 public Downloads, or fallback external files dir).
        val publicDir = runCatching {
            File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                DownloadSettings.SUBFOLDER,
            ).apply { mkdirs() }
        }.getOrNull()?.takeIf { it.exists() && it.canWrite() }

        val dir = publicDir ?: File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
            DownloadSettings.SUBFOLDER,
        ).apply { mkdirs() }

        val targetFile = uniqueFile(dir, safeName)
        if (!targetFile.exists()) targetFile.createNewFile()
        val pfd = ParcelFileDescriptor.open(
            targetFile,
            ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE,
        )
        return OpenedTarget(
            pfd = pfd,
            contentUri = fileToPlayableUri(targetFile).toString(),
            filePath = targetFile.absolutePath,
            displayPath = targetFile.absolutePath,
        )
    }

    /** Marks a MediaStore Downloads entry as finished (`IS_PENDING = 0`) so gallery & file apps see it. */
    fun finalizeTarget(contentUri: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && contentUri.startsWith("content://media/")) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                context.contentResolver.update(contentUri.toUri(), values, null, null)
            }
        }
    }

    fun deleteTargetFile(task: DownloadTask) {
        if (task.filePath.isNotBlank()) {
            runCatching { File(task.filePath).delete() }
        }
        if (task.contentUri.startsWith("content://media/")) {
            runCatching { context.contentResolver.delete(task.contentUri.toUri(), null, null) }
        }
    }

    fun existsOnDisk(task: DownloadTask): Boolean {
        if (task.filePath.isNotBlank()) {
            return File(task.filePath).exists()
        }
        if (task.contentUri.startsWith("content://")) {
            return runCatching {
                context.contentResolver.openFileDescriptor(task.contentUri.toUri(), "r")?.use { true } ?: false
            }.getOrDefault(false)
        }
        return false
    }

    private fun fileToPlayableUri(file: File): Uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrElse { Uri.fromFile(file) }

    companion object {
        fun sanitizeFilename(raw: String): String {
            val cleaned = raw.trim()
                .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_")
                .takeIf { it.isNotBlank() } ?: "video_${System.currentTimeMillis()}.mp4"
            return if (cleaned.contains('.')) cleaned else "$cleaned.mp4"
        }

        private fun uniqueFile(dir: File, name: String): File {
            var candidate = File(dir, name)
            if (!candidate.exists()) return candidate
            val dot = name.lastIndexOf('.')
            val stem = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            var i = 1
            while (candidate.exists()) {
                candidate = File(dir, "$stem ($i)$ext")
                i++
            }
            return candidate
        }

        private fun guessMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            else -> "video/mp4"
        }
    }
}
