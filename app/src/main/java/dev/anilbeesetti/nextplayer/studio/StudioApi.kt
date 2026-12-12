package dev.anilbeesetti.nextplayer.studio

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Battery-friendly HTTP client for the Encoder Studio web panel API (port 7000 on the VPS).
 * Reuses persistent keep-alive TCP sockets via OkHttp and skips JSON parsing completely
 * when the server payload has not changed since the previous poll.
 */
class StudioApi(private val baseUrl: () -> String) {

    @Volatile
    private var lastRawState: String? = null

    @Volatile
    private var lastParsedState: StudioState? = null

    fun invalidateCache() {
        lastRawState = null
        lastParsedState = null
    }

    /** Returns the latest [StudioState], reusing the previous immutable instance if unchanged. */
    suspend fun state(): StudioState = withContext(Dispatchers.IO) {
        val raw = request(method = "GET", path = "/api/state")
        val prevRaw = lastRawState
        val prevParsed = lastParsedState
        if (raw == prevRaw && prevParsed != null) {
            return@withContext prevParsed
        }
        val parsed = StudioParser.parseState(raw)
        lastRawState = raw
        lastParsedState = parsed
        parsed
    }

    suspend fun addToQueue(url: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("url", url).toString()
        val raw = request(method = "POST", path = "/api/add_queue", body = body)
        JSONObject(raw).optString("filename", "")
    }

    suspend fun startCluster() = post("/api/start_cluster")

    suspend fun stopCluster() = post("/api/stop_cluster")

    suspend fun wipeTraces() = post("/api/wipe_traces")

    suspend fun deleteQueueItem(id: Long) = post("/api/delete_queue/$id")

    suspend fun deleteVideo(id: Long) = post("/api/delete_video/$id")

    private suspend fun post(path: String) = withContext(Dispatchers.IO) {
        request(method = "POST", path = path, body = "{}")
        Unit
    }

    private fun request(method: String, path: String, body: String? = null): String {
        val url = baseUrl().trimEnd('/') + path
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
        if (method == "POST") {
            reqBuilder.post((body ?: "{}").toRequestBody(JSON_MEDIA_TYPE))
        } else {
            reqBuilder.get()
        }
        SHARED_CLIENT.newCall(reqBuilder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching { JSONObject(text).optString("error") }.getOrNull()
                throw IllegalStateException(msg?.takeIf { it.isNotBlank() } ?: "HTTP ${resp.code}")
            }
            return text
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        val SHARED_CLIENT: OkHttpClient = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
