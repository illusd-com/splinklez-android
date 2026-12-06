package cc.huhm.splinklez.assistant

import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.extras.Http
import cc.huhm.splinklez.extras.PageActivity
import cc.huhm.splinklez.extras.Net
import cc.huhm.splinklez.extras.objs
import cc.huhm.splinklez.extras.s
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.ZoneId

/** 代理人行事曆：Google 日曆連線狀態與近期行程，全部是原生畫面。連接要在系統瀏覽器完成 Google 授權。 */
class AgentCalendarActivity : PageActivity() {
    private lateinit var box: LinearLayout
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = frame("代理人", "Google 日曆與提醒", "行事曆")
        if (!signedIn()) { body.add(tv("請先在 App 登入，才能連接 Google 日曆。", 15f, dim = true), 18f); return }
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.add(box, 6f)
    }

    override fun onResume() {
        super.onResume()
        if (::box.isInitialized) refresh()
    }

    private fun refresh(): Unit = load(box) {
        val j = Http.call("GET", "/api/calendar?events=1")
        box.removeAllViews()
        if (!j.optBoolean("connected")) {
            box.add(tv("還沒有連接 Google 日曆。", 17f, bold = true, serif = true), 8f)
            box.add(tv("連接後，代理人可以幫你看近期行程、依你的要求新增行程。授權只要求 calendar.events 權限，在系統瀏覽器完成，隨時可以中斷。", 14f, dim = true), 6f)
            box.add(ui.button("在瀏覽器連接 Google 日曆", true) { openExternal(BuildConfig.API_BASE + "/api/auth/google/calendar") }, 14f)
            j.s("limitation").takeIf { it.isNotBlank() }?.let { box.add(tv(it, 12f, dim = true), 14f) }
            return@load
        }
        box.add(tv("已連接", 12f, dim = true).apply { letterSpacing = 0.1f }, 6f)
        box.add(tv(j.s("email").ifBlank { "Google 日曆" }, 17f, bold = true, serif = true), 2f)
        val up = j.optJSONObject("upcoming")
        section(box, "近期行程（兩週內）")
        val ev = up?.optJSONArray("events").objs()
        when {
            up != null && up.s("error").isNotBlank() -> box.add(tv(up.s("error"), 14f, dim = true), 6f)
            ev.isEmpty() -> box.add(tv("兩週內沒有行程。", 14f, dim = true), 6f)
            else -> rows(box, ev.map { e -> row(e.s("title").ifBlank { "（沒有標題）" }, listOf(whenText(e), e.s("location")).filter { it.isNotBlank() }.joinToString("　")) })
        }
        box.add(ui.button("中斷連接", false) {
            lifecycleScope.launch {
                runCatching { Http.call("DELETE", "/api/calendar") }.onSuccess { toast("已中斷連接"); refresh() }.onFailure { toast(Net.why(it)) }
            }
        }, 22f)
    }

    private fun whenText(e: JSONObject): String {
        val z = ZoneId.of("Asia/Taipei")
        fun f(iso: String) = runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(z) }.getOrNull()
        val a = f(e.s("start")) ?: return e.s("start")
        val day = "${a.monthValue}/${a.dayOfMonth}"
        return if (e.optBoolean("allDay")) "$day 整天" else "$day ${"%02d".format(a.hour)}:${"%02d".format(a.minute)}"
    }
}

/** 代理人角色：列出預設、預設集與自訂角色，點一下就切換使用中的角色。新增或編輯提示詞在網站上做。 */
class AgentRolesActivity : PageActivity() {
    private lateinit var box: LinearLayout
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = frame("代理人", "不同提示詞與工具", "角色")
        if (!signedIn()) { body.add(tv("請先在 App 登入，才能管理代理人角色。", 15f, dim = true), 18f); return }
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.add(box, 6f)
        refresh()
    }

    private fun refresh(): Unit = load(box) {
        val j = Http.call("GET", "/api/agent/roles")
        paint(j.s("activeId"), j.optJSONArray("roles").objs())
    }

    private fun paint(active: String, roles: List<JSONObject>) {
        box.removeAllViews()
        box.add(tv("點一個角色，之後對話就用它的提示詞與工具。", 13f, dim = true), 4f)
        rows(box, roles.map { r ->
            val on = r.s("id") == active
            val kind = when (r.s("kind")) { "custom" -> "自訂"; "preset" -> "預設集"; else -> "預設" }
            val prompt = r.s("prompt").replace('\n', ' ').take(60)
            row(r.s("name"), "$kind　$prompt", if (on) "使用中" else null) {
                if (!on) lifecycleScope.launch {
                    runCatching { Http.call("POST", "/api/agent/roles", JSONObject().put("activeId", r.s("id"))) }
                        .onSuccess { paint(it.s("activeId").ifBlank { r.s("id") }, it.optJSONArray("roles").objs().ifEmpty { roles }) }
                        .onFailure { toast(Net.why(it)) }
                }
            }.also { v -> if (on) v.alpha = 1f else v.alpha = 0.92f }
        })
        box.add(ui.button("在瀏覽器新增或編輯角色", false) { openExternal(BuildConfig.API_BASE + "/agent?tab=roles") }, 16f)
    }
}
