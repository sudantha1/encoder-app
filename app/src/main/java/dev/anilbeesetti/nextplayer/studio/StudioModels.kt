package dev.anilbeesetti.nextplayer.studio

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class ChunkState(
    val id: Int,
    val status: String,
    val pct: Float,
    val fps: Float,
    val worker: String,
)

@Immutable
data class AccountState(
    val id: String,
    val active: Int,
    val done: Int,
    val status: String,
)

@Immutable
data class LiveState(
    val mainRunning: Boolean = false,
    val forceStop: Boolean = false,
    val currentFilename: String = "Standing By",
    val phase: String = "IDLE",
    val dlPct: Float = 0f,
    val dlSpeed: String = "0.0 MB/s",
    val splitPct: Float = 0f,
    val encPct: Float = 0f,
    val upPct: Float = 0f,
    val upSpeed: String = "0.0 MB/s",
    val totalFps: Float = 0f,
    val activeWorkers: Int = 0,
    val doneChunks: Int = 0,
    val totalChunks: Int = 40,
    val traceStatus: String = "",
    val chunks: List<ChunkState> = emptyList(),
    val accounts: List<AccountState> = emptyList(),
) {
    /** Weighted pipeline progress: download 15%, split 10%, encode 60%, upload 15%. */
    val overallProgress: Float
        get() = (dlPct * 0.15f + splitPct * 0.10f + encPct * 0.60f + upPct * 0.15f)
            .coerceIn(0f, 100f) / 100f
}

@Immutable
data class QueueItem(
    val id: Long,
    val url: String,
    val filename: String,
    val status: String,
    val error: String,
    val createdAt: String,
)

@Immutable
data class VideoItem(
    val id: Long,
    val filename: String,
    val streamUrl: String,
    val inSizeMb: Double,
    val outSizeMb: Double,
    val createdAt: String,
) {
    val savedPercent: Int
        get() = if (inSizeMb > 0 && outSizeMb > 0 && inSizeMb > outSizeMb) {
            (((inSizeMb - outSizeMb) / inSizeMb) * 100).toInt()
        } else {
            0
        }
}

@Immutable
data class StudioState(
    val live: LiveState = LiveState(),
    val queue: List<QueueItem> = emptyList(),
    val videos: List<VideoItem> = emptyList(),
)

internal object StudioParser {

    fun parseState(raw: String): StudioState {
        val root = JSONObject(raw)
        return StudioState(
            live = parseLive(root.optJSONObject("live") ?: JSONObject()),
            queue = parseQueue(root.optJSONArray("queue") ?: JSONArray()),
            videos = parseVideos(root.optJSONArray("videos") ?: JSONArray()),
        )
    }

    private fun parseLive(o: JSONObject): LiveState {
        val chunksObj = o.optJSONObject("chunks")
        val chunks = buildList {
            chunksObj?.keys()?.forEach { key ->
                val c = chunksObj.optJSONObject(key) ?: return@forEach
                add(
                    ChunkState(
                        id = c.optInt("id", key.toIntOrNull() ?: 0),
                        status = c.optString("status", "idle"),
                        pct = c.optDouble("pct", 0.0).toFloat(),
                        fps = c.optDouble("fps", 0.0).toFloat(),
                        worker = c.optString("worker", "-"),
                    ),
                )
            }
        }.sortedBy { it.id }

        val accObj = o.optJSONObject("accounts")
        val accounts = buildList {
            accObj?.keys()?.forEach { key ->
                val a = accObj.optJSONObject(key) ?: return@forEach
                add(
                    AccountState(
                        id = key,
                        active = a.optInt("active", 0),
                        done = a.optInt("done", 0),
                        status = a.optString("status", "Idle"),
                    ),
                )
            }
        }

        return LiveState(
            mainRunning = o.optBoolean("main_running", false),
            forceStop = o.optBoolean("force_stop", false),
            currentFilename = o.optString("current_filename", "Standing By"),
            phase = o.optString("phase", "IDLE"),
            dlPct = o.optDouble("dl_pct", 0.0).toFloat(),
            dlSpeed = o.optString("dl_speed", "0.0 MB/s"),
            splitPct = o.optDouble("split_pct", 0.0).toFloat(),
            encPct = o.optDouble("enc_pct", 0.0).toFloat(),
            upPct = o.optDouble("up_pct", 0.0).toFloat(),
            upSpeed = o.optString("up_speed", "0.0 MB/s"),
            totalFps = o.optDouble("total_fps", 0.0).toFloat(),
            activeWorkers = o.optInt("active_workers", 0),
            doneChunks = o.optInt("done_chunks", 0),
            totalChunks = o.optInt("total_chunks", 40),
            traceStatus = o.optString("trace_status", ""),
            chunks = chunks,
            accounts = accounts,
        )
    }

    private fun parseQueue(arr: JSONArray): List<QueueItem> = List(arr.length()) { i ->
        val q = arr.getJSONObject(i)
        QueueItem(
            id = q.optLong("id"),
            url = q.optString("url"),
            filename = q.optString("filename"),
            status = q.optString("status", "pending"),
            error = q.optString("error", ""),
            createdAt = q.optString("created_at", ""),
        )
    }

    private fun parseVideos(arr: JSONArray): List<VideoItem> = List(arr.length()) { i ->
        val v = arr.getJSONObject(i)
        VideoItem(
            id = v.optLong("id"),
            filename = v.optString("filename"),
            streamUrl = v.optString("stream_url"),
            inSizeMb = v.optDouble("in_size_mb", 0.0),
            outSizeMb = v.optDouble("out_size_mb", 0.0),
            createdAt = v.optString("created_at", ""),
        )
    }
}
