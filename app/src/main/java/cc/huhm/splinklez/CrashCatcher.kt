package cc.huhm.splinklez

import android.app.AlertDialog
import android.content.Context
import android.os.Build
import android.util.Log
import cc.huhm.splinklez.extras.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Saves the last uncaught exception to a private file so the next launch can offer 「回報問題」.
 * The report sent to /api/app/crash is only the stack plus device model and Android version — no account, location, or other PII.
 */
object CrashCatcher {
    private const val TAG = "SpzCrash"
    private const val FILE = "last_crash.txt"
    private const val MAX = 32_000
    private val installed = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun install(ctx: Context) {
        if (!installed.compareAndSet(false, true)) return
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, error, "uncaught") }
            if (previous != null) previous.uncaughtException(thread, error)
            else {
                Log.e(TAG, "uncaught", error)
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    fun record(ctx: Context, error: Throwable, where: String) {
        Log.e(TAG, where, error)
        runCatching { write(ctx.applicationContext, error, where) }
    }

    fun pending(ctx: Context): String? = runCatching {
        val f = file(ctx)
        if (f.exists()) f.readText().takeIf { it.isNotBlank() } else null
    }.getOrNull()

    fun clear(ctx: Context) {
        runCatching { file(ctx).delete() }
    }

    /**
     * Auto-POST any file left by [BootProbe] / the uncaught handler.
     * Used because this phone never reached the 「回報問題」 dialog.
     */
    fun autoPostPending(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch {
            val crash = pending(app)
            val incomplete = BootProbe.pendingIncomplete(app)
            val text = listOfNotNull(crash, incomplete).joinToString("\n----\n")
            if (text.isBlank()) return@launch
            val ok = runCatching { post(app, text) }.getOrDefault(false)
            Log.i(TAG, "autoPost ok=$ok bytes=${text.length}")
            if (ok) {
                clear(app)
                BootProbe.clearIncomplete(app)
            }
        }
    }

    /** Offer to send the last crash. Never blocks the app from opening if the dialog fails. */
    fun offerReport(activity: android.app.Activity) {
        val text = pending(activity) ?: return
        runCatching {
            AlertDialog.Builder(activity)
                .setTitle("上次開啟時發生問題")
                .setMessage("要不要把錯誤紀錄送給我們？只會送出裝置型號、Android 版本和當下的錯誤內容，不含帳號或位置。")
                .setPositiveButton("回報問題") { _, _ ->
                    scope.launch {
                        val ok = runCatching { post(activity, text) }.getOrDefault(false)
                        if (ok) clear(activity)
                    }
                }
                .setNegativeButton("略過") { _, _ -> clear(activity) }
                .setOnCancelListener { clear(activity) }
                .show()
        }.onFailure { Log.e(TAG, "offerReport", it) }
    }

    private fun file(ctx: Context): File = File(ctx.noBackupFilesDir, FILE)

    private fun write(ctx: Context, error: Throwable, where: String) {
        val dir = ctx.noBackupFilesDir
        dir.mkdirs()
        val sw = StringWriter()
        sw.append("where=").append(where).append('\n')
        sw.append("version=").append(BuildConfig.VERSION_NAME)
            .append(" (").append(BuildConfig.VERSION_CODE.toString()).append(")\n")
        sw.append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        sw.append("android=").append(Build.VERSION.RELEASE)
            .append(" sdk=").append(Build.VERSION.SDK_INT.toString()).append('\n')
        sw.append("time=").append(System.currentTimeMillis().toString()).append('\n')
        sw.append("safeMode=").append(LaunchGuard.isSafe.toString()).append('\n')
        error.printStackTrace(PrintWriter(sw))
        file(ctx).writeText(sw.toString().take(MAX))
    }

    private fun post(ctx: Context, text: String): Boolean {
        val j = JSONObject()
            .put("versionName", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("model", Build.MODEL)
            .put("manufacturer", Build.MANUFACTURER)
            .put("androidVersion", Build.VERSION.RELEASE)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("safeMode", LaunchGuard.isSafe)
            .put("stack", (HookGuard.state() + (HookGuard.lastAutoDisabled?.let { " autoDisabled=$it" } ?: "") + "\n" + text).take(MAX))
        val body = j.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(BuildConfig.API_BASE.trimEnd('/') + "/api/app/crash")
            .header("accept", "application/json")
            .header("user-agent", Net.ua)
            .post(body)
            .build()
        Net.http.newCall(req).execute().use { res ->
            return res.isSuccessful
        }
    }
}
