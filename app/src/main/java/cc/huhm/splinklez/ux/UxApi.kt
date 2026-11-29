package cc.huhm.splinklez.ux

import cc.huhm.splinklez.extras.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.data.Graph

object UxApi {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun get(path: String, timeoutMs: Long = 15_000): JSONObject = Net.get(path, auth = true, timeoutMs = timeoutMs)

    suspend fun send(method: String, path: String, body: JSONObject? = null, timeoutMs: Long = 15_000): JSONObject =
        withTimeout(timeoutMs) {
            withContext(Dispatchers.IO) {
                val b = Request.Builder()
                    .url(BuildConfig.API_BASE + path)
                    .header("accept", "application/json")
                    .header("user-agent", Net.ua)
                runCatching { Graph.session.session.value?.token }.getOrNull()?.let { b.header("authorization", "Bearer $it") }
                val reqBody = body?.toString()?.toRequestBody(jsonType)
                when (method) {
                    "POST" -> b.post(reqBody ?: "".toRequestBody(jsonType))
                    "PATCH" -> b.patch(reqBody ?: "".toRequestBody(jsonType))
                    "PUT" -> b.put(reqBody ?: "".toRequestBody(jsonType))
                    "DELETE" -> if (reqBody != null) b.delete(reqBody) else b.delete()
                    else -> b.get()
                }
                Net.http.newCall(b.build()).execute().use { res ->
                    val text = res.body?.string().orEmpty()
                    val j = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
                    if (!res.isSuccessful) throw Net.HttpError(j.optString("error").ifBlank { "伺服器暫時沒有回應（${res.code}）" })
                    j
                }
            }
        }

    fun strings(a: JSONArray?): List<String> {
        if (a == null) return emptyList()
        return List(a.length()) { a.optString(it) }.filter { it.isNotBlank() }
    }
}
