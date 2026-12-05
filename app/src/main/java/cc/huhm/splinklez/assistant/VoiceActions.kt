package cc.huhm.splinklez.assistant

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import cc.huhm.splinklez.MainActivity
import cc.huhm.splinklez.announce.AnnouncementActivity
import cc.huhm.splinklez.announce.UpdateLogActivity
import cc.huhm.splinklez.alerts.Notifier
import cc.huhm.splinklez.extras.AgentConnectActivity
import cc.huhm.splinklez.extras.FacilitiesActivity
import cc.huhm.splinklez.extras.TyphoonActivity
import cc.huhm.splinklez.life.LifeHubActivity
import cc.huhm.splinklez.life.LifePaneActivity
import cc.huhm.splinklez.life.PomodoroActivity
import cc.huhm.splinklez.ux.CardArrangeActivity
import cc.huhm.splinklez.ux.NewsDeskActivity
import cc.huhm.splinklez.ux.PrivacyActivity
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/** Runs phone-side actions for the voice assistant: open screens, timers, alarms, calendar, other apps. */
object VoiceActions {
    private val OPEN = Regex("(?:幫我)?(?:打開|開啟|去|看一下|看看)(.+)")
    private val TIMER = Regex("(?:設|設定|定|幫我設)?(?:一個)?\\s*(?:計時器|倒數|提醒我)\\s*(?:(\\d+)\\s*(?:個)?\\s*(小時|钟头))?(?:\\s*(?:又|再|零))?\\s*(\\d+)?\\s*(?:分鐘|分)?")
    private val TIMER_MIN = Regex("(?:設|設定|定|幫我設)?(?:一個)?(?:計時器|倒數)\\s*(\\d+)\\s*(?:分鐘|分)")
    private val TIMER_HR = Regex("(?:設|設定|定)?(?:一個)?(?:計時器|倒數)\\s*(\\d+)\\s*(?:小時|鐘頭)")
    private val ALARM = Regex("(?:設|設定|定|幫我設)?(?:一個)?鬧鐘\\s*(?:到)?\\s*(早上|下午|晚上|中午)?\\s*(\\d{1,2})\\s*(?:點|:)\\s*(\\d{1,2})?")
    private val CAL = Regex("(?:幫我)?(?:加|新增|建立|寫)(?:一(?:個|筆))?\\s*(?:行事曆|行程|日曆)\\s*(.*)")
    private val APP = Regex("(?:打開|開啟)\\s*(?:「|『)?(.+?)(?:」|』)?(?:\\s*這個)?(?:應用程式|App|app)?$")

    data class Result(val spoken: String, val did: Boolean)

    /** Fast path for short, obvious commands. Null means the agent should handle it. */
    fun handleSpoken(ctx: Context, said: String): Result? {
        val s = said.trim().replace(" ", "")
        if (s.isBlank()) return null
        TIMER_MIN.find(said)?.let { m ->
            val min = m.groupValues[1].toIntOrNull() ?: return@let
            return timer(ctx, min * 60, "計時器")
        }
        TIMER_HR.find(said)?.let { m ->
            val hr = m.groupValues[1].toIntOrNull() ?: return@let
            return timer(ctx, hr * 3600, "計時器")
        }
        ALARM.find(said)?.let { m ->
            var hour = m.groupValues[2].toIntOrNull() ?: return@let
            val minute = m.groupValues[3].toIntOrNull() ?: 0
            val ap = m.groupValues[1]
            if (ap == "下午" || ap == "晚上") { if (hour < 12) hour += 12 }
            if (ap == "中午" && hour < 12) hour = 12
            if (hour == 24) hour = 0
            return alarm(ctx, hour, minute)
        }
        CAL.find(said)?.let { m ->
            val title = m.groupValues[1].trim().ifBlank { "行程" }
            return calendar(ctx, title)
        }
        val openTarget = OPEN.find(said)?.groupValues?.get(1)?.trim().orEmpty()
        if (openTarget.isNotBlank()) {
            val key = matchScreen(openTarget)
            if (key != null) {
                openScreen(ctx, key)
                return Result("好，已幫你打開${labelOf(key)}。", true)
            }
            if (APP.containsMatchIn(said) || openTarget.length in 2..20) {
                if (openApp(ctx, openTarget.removeSuffix("這個應用程式").removeSuffix("應用程式").removeSuffix("App").removeSuffix("app").trim())) {
                    return Result("好，已幫你打開$openTarget。", true)
                }
            }
        }
        return null
    }

    fun runPhone(ctx: Context, ev: JSONObject): Result {
        val action = ev.optString("action")
        val target = ev.optString("target")
        val title = ev.optString("title").ifBlank { ev.optString("query") }
        return when (action) {
            "open_screen" -> {
                val key = matchScreen(target) ?: target
                openScreen(ctx, key)
                Result("好，已打開${labelOf(key)}。", true)
            }
            "timer" -> {
                val minutes = ev.optInt("minutes", 0).coerceAtLeast(0)
                val secs = if (minutes > 0) minutes * 60 else ev.optInt("seconds", 0)
                timer(ctx, secs.coerceAtLeast(1), title.ifBlank { "計時器" })
            }
            "alarm" -> alarm(ctx, ev.optInt("hour", 7), ev.optInt("minute", 0))
            "reminder", "calendar" -> calendar(ctx, title.ifBlank { "行程" })
            "open_app" -> {
                val name = target.ifBlank { title }
                if (openApp(ctx, name)) Result("好，已打開$name。", true)
                else Result("我在手機上找不到「$name」。", false)
            }
            "web_search" -> {
                // Search is done server-side; opening a browser is a last resort.
                val q = title.ifBlank { target }
                if (q.isBlank()) Result("要搜什麼，再說一次。", false)
                else {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    Result("好，正在搜尋$q。", true)
                }
            }
            else -> Result("這個動作我這邊還沒做。", false)
        }
    }

    fun timer(ctx: Context, seconds: Int, message: String): Result {
        val sec = seconds.coerceIn(1, 24 * 3600)
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, sec)
            .putExtra(AlarmClock.EXTRA_MESSAGE, message)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (start(ctx, i)) {
            val min = (sec + 30) / 60
            Result(if (min <= 1) "好，已設一分鐘計時器。" else "好，已設${min}分鐘計時器。", true)
        } else Result("這支手機沒有辦法設計時器。", false)
    }

    fun alarm(ctx: Context, hour: Int, minute: Int): Result {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, m)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (start(ctx, i)) Result(String.format(Locale.TAIWAN, "好，已設 %d點%02d分的鬧鐘。", h, m), true)
        else Result("這支手機沒有辦法設鬧鐘。", false)
    }

    fun calendar(ctx: Context, title: String): Result {
        val startMs = System.currentTimeMillis() + 60 * 60 * 1000
        val i = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMs + 60 * 60 * 1000)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (start(ctx, i)) Result("已打開行事曆，幫你寫上$title。請看一下時間對不對。", true)
        else Result("這支手機沒有行事曆可以寫入。", false)
    }

    fun openScreen(ctx: Context, key: String) {
        val i = when (matchScreen(key) ?: key) {
            "news" -> Intent(ctx, NewsDeskActivity::class.java)
            "typhoon" -> Intent(ctx, TyphoonActivity::class.java)
            "facilities" -> Intent(ctx, FacilitiesActivity::class.java)
            "life" -> Intent(ctx, LifeHubActivity::class.java)
            "er" -> Intent(ctx, LifePaneActivity::class.java).putExtra(LifePaneActivity.EXTRA_SLUG, "er")
            "pomodoro" -> Intent(ctx, PomodoroActivity::class.java)
            "look" -> Intent(ctx, LookActivity::class.java)
            "calendar" -> Intent(ctx, AgentCalendarActivity::class.java)
            "roles" -> Intent(ctx, AgentRolesActivity::class.java)
            "tools" -> Intent(ctx, AgentConnectActivity::class.java)
            "privacy" -> Intent(ctx, PrivacyActivity::class.java)
            "assistant" -> Intent(ctx, AssistantSetupActivity::class.java)
            "announce" -> Intent(ctx, AnnouncementActivity::class.java)
            "updates" -> Intent(ctx, UpdateLogActivity::class.java)
            "cards" -> Intent(ctx, CardArrangeActivity::class.java)
            "chat" -> Intent(ctx, MainActivity::class.java).putExtra(Notifier.EXTRA_OPEN, "chat")
            "alerts", "weather", "quake", "oil", "exchange", "reservoir", "stocks", "home" ->
                Intent(ctx, MainActivity::class.java).putExtra(Notifier.EXTRA_OPEN, if (key == "home") "home" else (matchScreen(key) ?: key))
            else -> Intent(ctx, MainActivity::class.java)
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        start(ctx, i)
    }

    fun openApp(ctx: Context, name: String): Boolean {
        val q = name.trim()
        if (q.isBlank()) return false
        val pm = ctx.packageManager
        if (q.contains('.')) {
            val i = pm.getLaunchIntentForPackage(q)
            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); return start(ctx, i) }
        }
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
        val hit = apps.firstOrNull { it.loadLabel(pm).toString().contains(q, ignoreCase = true) }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().equals(q, ignoreCase = true) }
        if (hit != null) {
            val i = pm.getLaunchIntentForPackage(hit.activityInfo.packageName) ?: return false
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return start(ctx, i)
        }
        return false
    }

    fun matchScreen(raw: String): String? {
        val s = raw.trim().lowercase(Locale.ROOT).replace(" ", "").replace("的", "")
        return when {
            s.isBlank() -> null
            s.contains("新聞") || s.contains("news") -> "news"
            s.contains("颱風") || s.contains("typhoon") -> "typhoon"
            s.contains("防災") || s.contains("避難") || s.contains("設施") -> "facilities"
            s.contains("急診") -> "er"
            s.contains("番茄") -> "pomodoro"
            s.contains("生活") -> "life"
            s.contains("看圖") || s.contains("圖片") -> "look"
            s.contains("行事曆") || s.contains("日曆") || s.contains("行程") -> "calendar"
            s.contains("角色") -> "roles"
            s.contains("工具") && s.contains("代理") -> "tools"
            s.contains("隱私") -> "privacy"
            s.contains("語音") || s.contains("助理設定") || s.contains("喚醒") -> "assistant"
            s.contains("公告") -> "announce"
            s.contains("更新日誌") || s.contains("更新") && s.contains("日誌") -> "updates"
            s.contains("卡片") -> "cards"
            s.contains("對話") || s.contains("聊天") || s.contains("chat") -> "chat"
            s.contains("天氣") || s.contains("weather") -> "weather"
            s.contains("警報") || s.contains("防災卡") || s.contains("alert") -> "alerts"
            s.contains("地震") || s.contains("quake") -> "quake"
            s.contains("油價") || s == "油" -> "oil"
            s.contains("匯率") || s.contains("匯") -> "exchange"
            s.contains("水庫") || s.contains("水情") -> "reservoir"
            s.contains("股") || s.contains("盤") || s.contains("stock") -> "stocks"
            s.contains("首頁") || s.contains("頭版") || s == "home" -> "home"
            else -> null
        }
    }

    fun labelOf(key: String) = when (matchScreen(key) ?: key) {
        "news" -> "新聞"
        "typhoon" -> "颱風潛勢"
        "facilities" -> "防災設施"
        "life" -> "生活工具"
        "er" -> "急診壅塞"
        "pomodoro" -> "番茄鐘"
        "look" -> "看圖"
        "calendar" -> "行事曆"
        "roles" -> "角色"
        "tools" -> "代理人工具"
        "privacy" -> "資料與隱私"
        "assistant" -> "語音設定"
        "announce" -> "公告"
        "updates" -> "更新日誌"
        "cards" -> "調整卡片"
        "chat" -> "對話"
        "weather" -> "天氣"
        "alerts" -> "警報"
        "quake" -> "地震"
        "oil" -> "油價"
        "exchange" -> "匯率"
        "reservoir" -> "水庫"
        "stocks" -> "股市"
        else -> "首頁"
    }

    private fun start(ctx: Context, i: Intent): Boolean = try {
        ctx.startActivity(i)
        true
    } catch (_: Exception) {
        false
    }
}
