package dev.anilbeesetti.nextplayer.studio.download

import androidx.compose.runtime.Immutable
import java.util.Locale

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
}

@Immutable
data class SegmentProgress(
    val start: Long,
    val current: Long,
    val end: Long,
) {
    val fraction: Float
        get() = if (end > start) {
            ((current - start).toDouble() / (end - start + 1).toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

@Immutable
data class DownloadTask(
    val id: String,
    val url: String,
    val filename: String,
    val status: DownloadStatus,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val segments: List<SegmentProgress> = emptyList(),
    val contentUri: String = "",
    val filePath: String = "",
    val displayPath: String = "",
    val supportsRange: Boolean = false,
    val interruptedByNetwork: Boolean = false,
    val error: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val completedAtMs: Long = 0L,
) {
    val progressFraction: Float
        get() = when {
            status == DownloadStatus.COMPLETED -> 1f
            totalBytes > 0L -> (downloadedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
            else -> 0f
        }

    val progressPercentText: String
        get() = when {
            status == DownloadStatus.COMPLETED -> "100%"
            totalBytes > 0L -> String.format(Locale.US, "%.1f%%", progressFraction * 100f)
            downloadedBytes > 0L -> formatBytes(downloadedBytes)
            else -> "0%"
        }

    val sizeProgressText: String
        get() = if (totalBytes > 0L) {
            "${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}"
        } else {
            formatBytes(downloadedBytes)
        }

    val speedText: String
        get() = if (speedBytesPerSec > 0L) "${formatBytes(speedBytesPerSec)}/s" else "0 B/s"

    val etaText: String
        get() = formatEta(etaSeconds)
}

@Immutable
data class DownloadSettings(
    val folderDisplay: String = DEFAULT_FOLDER_DISPLAY,
    val simultaneousDownloads: Int = 1,
    val threadsPerDownload: Int = 6,
    val speedLimitKbps: Int = 0, // 0 = MAX (unlimited)
    val smartDownload: Boolean = true,
    val autoResume: Boolean = true,
) {
    val speedLimitLabel: String
        get() = when {
            speedLimitKbps <= 0 -> "MAX"
            speedLimitKbps >= 1024 -> String.format(Locale.US, "%.1f MB/s", speedLimitKbps / 1024f)
            else -> "$speedLimitKbps KB/s"
        }

    companion object {
        const val SUBFOLDER = "EncoderStudio"
        const val DEFAULT_FOLDER_DISPLAY = "/storage/emulated/0/Download/$SUBFOLDER"
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

fun formatEta(seconds: Long): String {
    if (seconds < 0L) return "Calculating…"
    if (seconds == 0L) return "Almost done"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return when {
        h > 0 -> "${h}h ${m}m left"
        m > 0 -> "${m}m ${s}s left"
        else -> "${s}s left"
    }
}
