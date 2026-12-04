package cc.huhm.splinklez

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 1.5.11 safety net for the VersionPatch hooks (code injected into the recovered 1.1.0 Compose bytecode).
 *
 * - Flags are read ONCE per process (Application.onCreate) and never change while it runs, so a hook
 *   is either always or never called in a composition: no slot-table shape change mid-run.
 * - Remote kill switch: /api/app/version → "disabledHooks": ["weather", ...] (or "all"), saved for the
 *   next launch. Missing / unreadable = every hook on.
 * - Local auto-disable: Compose does not allow try/catch around composable calls, so a hook crash
 *   cannot be caught in-frame. Instead, if the last crash of THIS versionCode has a hook (or the
 *   recovered function it is injected into) as its first app frame, that hook is turned off for this
 *   versionCode on the next launch, and the crash is still auto-reported with the guard state.
 */
object HookGuard {
    private const val TAG = "SpzHooks"
    private const val PREF = "hook_guard"
    const val TICKER = "ticker"
    const val WEATHER = "weather"
    const val NEWS_LIVE = "newsLive"
    const val CHAT_BIND = "chatBind"
    const val MESSAGE_FAIL = "messageFail"
    const val VM_FAIL = "vmFail"
    const val TREND = "trend"
    const val ALERTS = "alerts"

    /** first app frame → hook. Order matters: Spz* names before host names. */
    private val FRAMES = listOf(
        "PolishHooksKt.SpzTicker" to TICKER, "MastheadKt.Ticker" to TICKER,
        "PolishHooksKt.SpzWeatherStamp" to WEATHER, "HomeScreenKt.WeatherPanel" to WEATHER,
        "PolishHooksKt.SpzNewsLive" to NEWS_LIVE, "ux.TwinfoLive" to NEWS_LIVE, "HomeScreenKt.NewsPanel" to NEWS_LIVE,
        "PolishHooksKt.SpzChatBind" to CHAT_BIND, "ChatScreenKt.ChatScreen" to CHAT_BIND,
        "PolishHooksKt.SpzMessageFail" to MESSAGE_FAIL, "ChatScreenKt.MessageBlock" to MESSAGE_FAIL,
        "PolishHooksKt.SpzVmFail" to VM_FAIL, "VmUiKt.VmLine" to VM_FAIL,
        "SpzWeatherKt.SpzTrend" to TREND, "WeatherDetailScreenKt.Trend" to TREND,
        "AlertsExtrasKt" to ALERTS,
    )

    @Volatile private var disabled: Set<String> = emptySet()
    @Volatile private var loaded = false
    @Volatile var lastAutoDisabled: String? = null
        private set

    fun on(name: String): Boolean = !(name in disabled || "all" in disabled)

    fun state(): String = "hooksOff=" + disabled.sorted().joinToString(",").ifEmpty { "-" }

    /** Call once, early (Application.onCreate), before any Compose. Never throws. */
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val app = ctx.applicationContext
            val p = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val code = BuildConfig.VERSION_CODE
            var local = if (p.getInt("local_code", -1) == code) p.getStringSet("local", emptySet())!!.toSet() else emptySet()
            val hit = attribute(app)
            if (hit != null && hit !in local) {
                local = local + hit
                lastAutoDisabled = hit
                Log.w(TAG, "auto-disabled hook $hit after a crash in it")
            }
            p.edit().putInt("local_code", code).putStringSet("local", local).apply()
            val remote = p.getStringSet("remote", emptySet())!!.toSet()
            disabled = local + remote
        }.onFailure { Log.e(TAG, "load", it) }
    }

    /** Hook to disable from the pending crash file, if it is from this versionCode. */
    private fun attribute(app: Context): String? {
        val f = File(app.noBackupFilesDir, "last_crash.txt")
        if (!f.exists()) return null
        val text = f.readText()
        val ver = Regex("version=\\S+ \\((\\d+)\\)").find(text)?.groupValues?.get(1)?.toIntOrNull()
        if (ver != BuildConfig.VERSION_CODE) return null
        val first = text.lineSequence().map { it.trim() }
            .firstOrNull { it.startsWith("at cc.huhm.splinklez.") } ?: return null
        return FRAMES.firstOrNull { first.contains(it.first) }?.second
    }

    /** Background: read disabledHooks from /api/app/version for the next launch. */
    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        Thread({
            runCatching {
                val c = URL(BuildConfig.API_BASE.trimEnd('/') + "/api/app/version").openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000
                c.setRequestProperty("accept", "application/json")
                val body = try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
                val arr = JSONObject(body).optJSONArray("disabledHooks")
                val set = HashSet<String>()
                if (arr != null) for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(set::add)
                app.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putStringSet("remote", set).apply()
                Log.i(TAG, "remote disabledHooks=$set (applies next launch)")
            }.onFailure { Log.w(TAG, "refresh: ${it.javaClass.simpleName}") }
        }, "spz-hook-switch").apply { isDaemon = true }.start()
    }
}
