package cc.huhm.splinklez.assistant

import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.data.UnauthorizedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Applies a voice yes/no to the same confirm payloads the web chat would apply on screen. */
object VoiceConfirm {
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()

    fun soundsYes(said: String): Boolean {
        val s = said.trim().lowercase().replace(" ", "")
        if (s.isBlank()) return false
        if (listOf("不要", "不用", "先不要", "取消", "算了", "否", "no", "nope").any { s.contains(it) }) return false
        return listOf("好", "要", "對", "行", "可以", "確定", "套用", "執行", "嗯", "yes", "ok", "okay").any { s.contains(it) }
    }

    fun soundsNo(said: String): Boolean {
        val s = said.trim().lowercase().replace(" ", "")
        return listOf("不要", "不用", "先不要", "取消", "算了", "否", "no", "nope").any { s.contains(it) }
    }

    suspend fun applySettings(alerts: JSONObject?, settings: JSONObject?) {
        if (settings != null && settings.length() > 0) call("PATCH", "/api/settings", settings)
        if (alerts != null && alerts.length() > 0) call("PUT", "/api/alerts/prefs", alerts)
    }

    suspend fun decideTool(id: String, run: Boolean) {
        call("POST", "/api/agent/tool-calls/$id", JSONObject().put("action", if (run) "run" else "cancel"))
    }

    private suspend fun call(method: String, path: String, body: JSONObject) = withContext(Dispatchers.IO) {
        val token = Graph.session.session.value?.token ?: throw UnauthorizedException()
        val req = Request.Builder()
            .url(BuildConfig.API_BASE + path)
            .header("authorization", "Bearer $token")
            .header("user-agent", "Splinklez-Android/" + BuildConfig.VERSION_NAME)
            .method(method, body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { res ->
            if (res.code == 401) throw UnauthorizedException()
            if (!res.isSuccessful) throw IllegalStateException("沒有套用成功")
        }
    }
}
