package dev.anilbeesetti.nextplayer.studio.download

import android.content.ContentUris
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

internal data class ScannedDownloadFile(
    val contentUri: String,
    val filePath: String,
    val filename: String,
    val displayPath: String,
    val sizeBytes: Long,
    val modifiedAtMs: Long,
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

    /**
     * Scans the EncoderStudio downloads folder once on app startup across:
     * 1. MediaStore.Downloads (API 29+) — always visible for app-owned files, detects external renames & deletes.
     * 2. MediaStore.Video (API 29+) — discovers videos added/renamed by external file managers when media permission is granted.
     * 3. Direct filesystem directories (`/storage/emulated/0/Download/EncoderStudio` + app fallback dir).
     */
    fun scanDownloadFolder(): List<ScannedDownloadFile> {
        val byName = LinkedHashMap<String, ScannedDownloadFile>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryMediaStoreCollection(MediaStore.Downloads.EXTERNAL_CONTENT_URI, byName)
            queryMediaStoreCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, byName)
        }

        val candidateDirs = listOfNotNull(
            runCatching {
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    DownloadSettings.SUBFOLDER,
                )
            }.getOrNull(),
            runCatching {
                File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                    DownloadSettings.SUBFOLDER,
                )
            }.getOrNull(),
        ).distinctBy { it.absolutePath }

        for (dir in candidateDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (file in children) {
                if (!file.isFile || file.length() <= 0L) continue
                if (!isVideoFile(file.name)) continue
                val key = file.name.lowercase()
                val existing = byName[key]
                if (existing != null) {
                    if (existing.filePath.isBlank()) {
                        byName[key] = existing.copy(filePath = file.absolutePath)
                    }
                } else {
                    byName[key] = ScannedDownloadFile(
                        contentUri = fileToPlayableUri(file).toString(),
                        filePath = file.absolutePath,
                        filename = file.name,
                        displayPath = file.absolutePath,
                        sizeBytes = file.length(),
                        modifiedAtMs = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                    )
                }
            }
        }

        return byName.values.sortedByDescending { it.modifiedAtMs }
    }

    /** Queries a specific MediaStore URI directly in case a file was renamed outside standard RELATIVE_PATH formatting. */
    fun querySingleMediaStoreUri(contentUri: String): ScannedDownloadFile? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !contentUri.startsWith("content://media/")) {
            return null
        }
        val uri = contentUri.toUri()
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.IS_PENDING,
        )
        return runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val pending = c.getInt(c.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_PENDING))
                if (pending != 0) return@use null
                val name = c.getString(c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME))
                    ?.takeIf { it.isNotBlank() } ?: return@use null
                val relPath = c.getString(c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)).orEmpty()
                if (!relPath.contains(DownloadSettings.SUBFOLDER, ignoreCase = true)) return@use null
                val size = c.getLong(c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE))
                if (size <= 0L) return@use null
                val modSec = c.getLong(c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED))
                ScannedDownloadFile(
                    contentUri = contentUri,
                    filePath = "",
                    filename = name,
                    displayPath = "${DownloadSettings.DEFAULT_FOLDER_DISPLAY}/$name",
                    sizeBytes = size,
                    modifiedAtMs = if (modSec > 0L) modSec * 1000L else System.currentTimeMillis(),
                )
            }
        }.getOrNull()
    }

    private fun queryMediaStoreCollection(
        collectionUri: Uri,
        outByName: LinkedHashMap<String, ScannedDownloadFile>,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.IS_PENDING,
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
        val args = arrayOf("%${DownloadSettings.SUBFOLDER}%")
        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"

        runCatching {
            context.contentResolver.query(collectionUri, projection, selection, args, sortOrder)?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val modIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val relIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)

                while (c.moveToNext()) {
                    val relPath = c.getString(relIdx).orEmpty()
                    if (!relPath.contains(DownloadSettings.SUBFOLDER, ignoreCase = true)) continue
                    val name = c.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: continue
                    if (!isVideoFile(name)) continue
                    val size = c.getLong(sizeIdx)
                    if (size <= 0L) continue
                    val id = c.getLong(idIdx)
                    val modSec = c.getLong(modIdx)
                    val itemUri = ContentUris.withAppendedId(collectionUri, id).toString()
                    val key = name.lowercase()
                    if (!outByName.containsKey(key)) {
                        outByName[key] = ScannedDownloadFile(
                            contentUri = itemUri,
                            filePath = "",
                            filename = name,
                            displayPath = "${DownloadSettings.DEFAULT_FOLDER_DISPLAY}/$name",
                            sizeBytes = size,
                            modifiedAtMs = if (modSec > 0L) modSec * 1000L else System.currentTimeMillis(),
                        )
                    }
                }
            }
        }
    }

    private fun fileToPlayableUri(file: File): Uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrElse { Uri.fromFile(file) }

    companion object {
        private val VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "webm", "mov", "avi", "m4v", "ts", "flv", "3gp", "wmv", "mpg", "mpeg",
        )

        fun isVideoFile(name: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext in VIDEO_EXTENSIONS
        }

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
