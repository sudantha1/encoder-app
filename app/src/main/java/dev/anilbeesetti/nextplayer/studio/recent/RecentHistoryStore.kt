package dev.anilbeesetti.nextplayer.studio.recent

import android.content.Context
import androidx.compose.runtime.Immutable
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class RecentVideoItem(
    val id: String,
    val filename: String,
    val playUri: String,
    val remoteUrl: String = "",
    val isOffline: Boolean = false,
    val sizeText: String = "",
    val watchedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Persists recently watched videos and strictly enforces a rolling 7-day retention window.
 * Entries older than 7 days are automatically pruned on load, startup, and write.
 */
class RecentHistoryStore private constructor(appContext: Context) {

    private val stateFile = File(appContext.filesDir, "encoder_recent_v1.json")
    private val tempFile = File(appContext.filesDir, "encoder_recent_v1.json.tmp")
    private val lock = Any()

    private val _items = MutableStateFlow<List<RecentVideoItem>>(emptyList())
    val items: StateFlow<List<RecentVideoItem>> = _items.asStateFlow()

    init {
        loadAndPrune()
    }

    fun pruneExpired() {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val current = _items.value
            val valid = current.filter { now - it.watchedAtMs <= SEVEN_DAYS_MS }
            if (valid.size != current.size) {
                _items.value = valid
                saveLocked(valid)
            }
        }
    }

    fun recordPlay(
        filename: String,
        playUri: String,
        remoteUrl: String = "",
        isOffline: Boolean = false,
        sizeText: String = "",
    ) {
        val cleanUri = playUri.trim()
        if (cleanUri.isBlank()) return
        val now = System.currentTimeMillis()
        val dedupeKey = remoteUrl.trim().ifBlank { cleanUri }
        val stableId = "rec_${dedupeKey.hashCode().toUInt().toString(16)}"

        synchronized(lock) {
            val previous = _items.value.firstOrNull {
                it.id == stableId ||
                    it.playUri == cleanUri ||
                    (remoteUrl.isNotBlank() && it.remoteUrl == remoteUrl)
            }
            val updatedItem = RecentVideoItem(
                id = previous?.id ?: stableId,
                filename = filename.ifBlank { previous?.filename ?: "Video" },
                playUri = cleanUri,
                remoteUrl = remoteUrl.ifBlank { previous?.remoteUrl.orEmpty() },
                isOffline = isOffline,
                sizeText = sizeText.ifBlank { previous?.sizeText.orEmpty() },
                watchedAtMs = now,
            )
            val next = buildList {
                add(updatedItem)
                for (entry in _items.value) {
                    if (entry.id == updatedItem.id) continue
                    if (entry.playUri == cleanUri) continue
                    if (remoteUrl.isNotBlank() && entry.remoteUrl == remoteUrl) continue
                    if (now - entry.watchedAtMs <= SEVEN_DAYS_MS) {
                        add(entry)
                    }
                }
            }.sortedByDescending { it.watchedAtMs }

            _items.value = next
            saveLocked(next)
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val next = _items.value.filterNot { it.id == id }
            _items.value = next
            saveLocked(next)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            _items.value = emptyList()
            saveLocked(emptyList())
        }
    }

    private fun loadAndPrune() {
        synchronized(lock) {
            val source = when {
                stateFile.exists() -> stateFile
                tempFile.exists() -> tempFile
                else -> {
                    _items.value = emptyList()
                    return
                }
            }
            val now = System.currentTimeMillis()
            val loaded = runCatching {
                val arr = JSONArray(source.readText())
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val watchedAt = o.optLong("watchedAtMs", 0L)
                        if (watchedAt <= 0L || now - watchedAt > SEVEN_DAYS_MS) continue
                        val uri = o.optString("playUri", "")
                        if (uri.isBlank()) continue
                        add(
                            RecentVideoItem(
                                id = o.optString("id"),
                                filename = o.optString("filename", "Video"),
                                playUri = uri,
                                remoteUrl = o.optString("remoteUrl", ""),
                                isOffline = o.optBoolean("isOffline", false),
                                sizeText = o.optString("sizeText", ""),
                                watchedAtMs = watchedAt,
                            ),
                        )
                    }
                }.sortedByDescending { it.watchedAtMs }
            }.getOrDefault(emptyList())

            _items.value = loaded
            // Persist pruned list if expired entries were filtered out.
            saveLocked(loaded)
        }
    }

    private fun saveLocked(list: List<RecentVideoItem>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { item ->
                arr.put(
                    JSONObject()
                        .put("id", item.id)
                        .put("filename", item.filename)
                        .put("playUri", item.playUri)
                        .put("remoteUrl", item.remoteUrl)
                        .put("isOffline", item.isOffline)
                        .put("sizeText", item.sizeText)
                        .put("watchedAtMs", item.watchedAtMs),
                )
            }
            tempFile.writeText(arr.toString())
            if (!tempFile.renameTo(stateFile)) {
                stateFile.writeText(arr.toString())
                tempFile.delete()
            }
        }
    }

    companion object {
        const val SEVEN_DAYS_MS: Long = 7L * 24L * 60L * 60L * 1000L

        @Volatile
        private var instance: RecentHistoryStore? = null

        fun getInstance(context: Context): RecentHistoryStore {
            return instance ?: synchronized(this) {
                instance ?: RecentHistoryStore(context.applicationContext).also { instance = it }
            }
        }
    }
}

fun formatRelativeWatchedTime(watchedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val diffMs = (nowMs - watchedAtMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = diffMs / 3_600_000L
    val days = diffMs / 86_400_000L
    return when {
        mins < 1L -> "Just now"
        mins < 60L -> "${mins}m ago"
        hours < 24L -> "${hours}h ago"
        days == 1L -> "Yesterday"
        else -> "${days}d ago"
    }
}
