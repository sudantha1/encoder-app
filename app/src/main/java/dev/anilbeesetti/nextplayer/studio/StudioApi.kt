package dev.anilbeesetti.nextplayer.studio

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Thin client for the Encoder Studio web panel API (port 7000 on the VPS). */
class StudioApi(private val baseUrl: () -> String) {

    suspend fun state(): StudioState = withContext(Dispatchers.IO) {
        StudioParser.parseState(request(method = "GET", path = "/api/state"))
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
        val url = URL(baseUrl().trimEnd('/') + path)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 6_000
            readTimeout = 12_000
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-store")
        }
        try {
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).optString("error") }.getOrNull()
                throw IllegalStateException(msg?.takeIf { it.isNotBlank() } ?: "HTTP $code")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }
}
