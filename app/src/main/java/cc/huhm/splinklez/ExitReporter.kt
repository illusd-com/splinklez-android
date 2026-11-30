package cc.huhm.splinklez

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import cc.huhm.splinklez.extras.Net
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * At process start, reads [ActivityManager.getHistoricalProcessExitReasons] (API 30+)
 * and auto-POSTs any new entries (including native tombstones / ANR traces) to
 * /api/app/crash. No user action required.
 */
object ExitReporter {
    private const val TAG = "SpzExit"
    private const val PREF = "exit_reporter"
    private const val KEY_LAST_TS = "last_posted_ts"
    private const val TRACE_MAX = 200 * 1024
    private val started = AtomicBoolean(false)
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "spz-exit").apply { isDaemon = true }
    }

    fun install(ctx: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = ctx.applicationContext
        io.execute {
            runCatching { scan(app) }.onFailure { Log.e(TAG, "scan", it) }
        }
    }

    private fun scan(app: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val list = try {
            am.getHistoricalProcessExitReasons(app.packageName, 0, 5)
        } catch (t: Throwable) {
            Log.e(TAG, "getHistoricalProcessExitReasons", t)
            return
        }
        if (list.isNullOrEmpty()) return
        val p = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val last = p.getLong(KEY_LAST_TS, 0L)
        val fresh = list.filter { it.timestamp > last }.sortedBy { it.timestamp }
        if (fresh.isEmpty()) return
        var maxTs = last
        for (info in fresh) {
            val ok = post(app, info)
            Log.i(TAG, "posted reason=${reasonName(info.reason)} ts=${info.timestamp} ok=$ok")
            if (ok) maxTs = maxOf(maxTs, info.timestamp)
        }
        if (maxTs > last) p.edit().putLong(KEY_LAST_TS, maxTs).commit()
    }

    private fun reasonName(r: Int): String = when (r) {
        ApplicationExitInfo.REASON_UNKNOWN -> "UNKNOWN"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        else -> "REASON_$r"
    }

    private fun readTrace(info: ApplicationExitInfo): String? {
        val ins = try {
            info.traceInputStream
        } catch (_: Throwable) {
            null
        } ?: return null
        ins.use { s ->
            val buf = ByteArray(TRACE_MAX)
            var n = 0
            while (n < buf.size) {
                val r = s.read(buf, n, buf.size - n)
                if (r <= 0) break
                n += r
            }
            if (n == 0) return null
            return String(buf, 0, n, Charsets.UTF_8)
        }
    }

    private fun post(app: Context, info: ApplicationExitInfo): Boolean {
        val trace = readTrace(info)
        val exit = JSONObject()
            .put("reason", info.reason)
            .put("reasonName", reasonName(info.reason))
            .put("description", info.description ?: JSONObject.NULL)
            .put("status", info.status)
            .put("timestamp", info.timestamp)
            .put("pid", info.pid)
            .put("importance", info.importance)
            .put("pss", info.pss)
            .put("rss", info.rss)
            .put("traceBytes", trace?.toByteArray(Charsets.UTF_8)?.size ?: 0)
        val stack = buildString {
            append("where=exitReasons\n")
            append("version=").append(BuildConfig.VERSION_NAME)
            append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
            append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
            append("android=").append(Build.VERSION.RELEASE)
            append(" sdk=").append(Build.VERSION.SDK_INT).append('\n')
            append("safeMode=").append(LaunchGuard.isSafe).append('\n')
            append("reason=").append(reasonName(info.reason)).append(" (").append(info.reason).append(")\n")
            append("status=").append(info.status).append('\n')
            append("timestamp=").append(info.timestamp).append('\n')
            append("pid=").append(info.pid).append('\n')
            append("description=").append(info.description ?: "").append('\n')
            if (trace != null) {
                append("---- trace ----\n")
                append(trace)
            }
        }
        val j = JSONObject()
            .put("versionName", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("model", Build.MODEL)
            .put("manufacturer", Build.MANUFACTURER)
            .put("androidVersion", Build.VERSION.RELEASE)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("safeMode", LaunchGuard.isSafe)
            .put("exit_info", exit)
            .put("stack", stack.take(TRACE_MAX + 4_096))
        val body = j.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(BuildConfig.API_BASE.trimEnd('/') + "/api/app/crash")
            .header("accept", "application/json")
            .header("user-agent", Net.ua)
            .post(body)
            .build()
        return Net.http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) Log.e(TAG, "http ${res.code}")
            res.isSuccessful
        }
    }
}
