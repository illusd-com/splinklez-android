package cc.huhm.splinklez.extras

import android.app.AlertDialog
import android.os.Bundle
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import cc.huhm.splinklez.BuildConfig
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 代理人工具（自訂工具・MCP 連接・等你確認的工具呼叫）: native lists fed by /api/agent/….
 * Approve or cancel a parked call, switch tools on or off, remove them. Creating a tool is done on the website (opens the browser).
 */
class AgentConnectActivity : PageActivity() {
    private lateinit var box: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = frame("代理人", "自訂工具・MCP", "代理人工具")
        if (!signedIn()) { body.add(tv("請先在 App 登入，才能設定代理人的自訂工具和 MCP 連接。", 15f, dim = true), 18f); return }
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.add(box, 4f)
        refresh()
    }

    private fun refresh(): Unit = load(box) {
        val conn = Http.call("GET", "/api/agent/connectors")
        val pending = Http.call("GET", "/api/agent/tool-calls?pending=1").optJSONArray("calls").objs()
        val recent = runCatching { Http.call("GET", "/api/agent/tool-calls").optJSONArray("calls").objs() }.getOrDefault(emptyList())
        box.removeAllViews()

        section(box, "等你確認", 8f)
        if (pending.isEmpty()) box.add(tv("目前沒有等你確認的工具呼叫。", 14f, dim = true), 6f)
        pending.forEachIndexed { i, c ->
            val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, ui.px(10f), 0, ui.px(10f)) }
            v.addView(tv(c.s("label"), 16f, bold = true))
            c.s("args").takeIf { it.isNotBlank() }?.let { v.addView(tv(it.take(240), 13f, dim = true), ui.lp(top = 2f)) }
            val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            btns.addView(ui.button("執行", true) { decide(c.s("id"), "run") })
            btns.addView(ui.button("取消", false) { decide(c.s("id"), "cancel") }, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = ui.px(10f) })
            v.addView(btns, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, top = 8f))
            box.addView(v); box.line(0f); rise(v, i, ui)
        }

        section(box, "自訂工具")
        val tools = conn.optJSONArray("tools").objs()
        if (tools.isEmpty()) box.add(tv("還沒有自訂工具。", 14f, dim = true), 6f)
        rows(box, tools.map { t -> itemRow(t.s("name"), "${t.s("method")}　${t.s("description").take(70)}", t.optBoolean("enabled"),
            onToggle = { on -> patchTool(t, on) }, onRemove = { remove("tool", t.s("id"), t.s("name")) }) })

        section(box, "MCP 連接")
        val servers = conn.optJSONArray("servers").objs()
        if (servers.isEmpty()) box.add(tv("還沒有連接 MCP 伺服器。", 14f, dim = true), 6f)
        rows(box, servers.map { s -> itemRow(s.s("name"), "${s.s("transport")}　${s.optJSONArray("tools")?.length() ?: 0} 個工具", s.optBoolean("enabled"),
            onToggle = { on -> patchServer(s.s("id"), on) }, onRemove = { remove("mcp", s.s("id"), s.s("name")) }) })

        section(box, "最近七天的呼叫")
        if (recent.isEmpty()) box.add(tv("最近沒有工具呼叫。", 14f, dim = true), 6f)
        rows(box, recent.take(10).map { c -> row(c.s("label"), c.s("result").take(80).ifBlank { null }, statusText(c.s("status"))) })

        box.add(ui.button("在瀏覽器新增工具或 MCP 連接", false) { openExternal(BuildConfig.API_BASE + "/agent?tab=connect") }, 20f)
    }

    private fun statusText(s: String) = when (s) { "pending" -> "等確認"; "done", "ok" -> "完成"; "cancelled", "canceled" -> "已取消"; "expired" -> "已過期"; "error", "failed" -> "失敗"; else -> s }

    private fun itemRow(title: String, sub: String, enabled: Boolean, onToggle: (Boolean) -> Unit, onRemove: () -> Unit): LinearLayout {
        val v = row(title, sub)
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        line.addView(CheckBox(this).apply { text = "啟用"; setTextColor(ui.palette.text); isChecked = enabled; setOnCheckedChangeListener { _, on -> onToggle(on) } })
        line.addView(tv("移除", 13.5f).apply { setTextColor(0xffb42a1a.toInt()); setPadding(ui.px(18f), ui.px(10f), ui.px(8f), ui.px(10f)); setOnClickListener { onRemove() } })
        v.addView(line, ui.lp(top = 2f))
        return v
    }

    private fun decide(id: String, action: String) {
        lifecycleScope.launch {
            runCatching { Http.call("POST", "/api/agent/tool-calls/$id", JSONObject().put("action", action), timeoutMs = 70_000) }
                .onSuccess { toast(if (action == "run") "已執行" else "已取消"); refresh() }
                .onFailure { toast(Net.why(it)) }
        }
    }

    private fun patchTool(t: JSONObject, on: Boolean) {
        val body = JSONObject().put("name", t.s("name")).put("description", t.s("description")).put("url", t.s("url"))
            .put("method", t.s("method")).put("params", t.optJSONObject("params")?.toString() ?: "")
            .put("writes", t.optBoolean("writes")).put("enabled", on)
        t.s("headerName").takeIf { it.isNotBlank() }?.let { body.put("headerName", it) }
        lifecycleScope.launch { runCatching { Http.call("PATCH", "/api/agent/connectors/${t.s("id")}?kind=tool", body) }.onFailure { toast(Net.why(it)); refresh() } }
    }

    private fun patchServer(id: String, on: Boolean) {
        lifecycleScope.launch { runCatching { Http.call("PATCH", "/api/agent/connectors/$id?kind=mcp", JSONObject().put("enabled", on)) }.onFailure { toast(Net.why(it)); refresh() } }
    }

    private fun remove(kind: String, id: String, name: String) {
        AlertDialog.Builder(this).setTitle("移除「$name」？").setMessage("移除後，代理人就不能再用它。")
            .setNegativeButton("取消", null)
            .setPositiveButton("移除") { _, _ ->
                lifecycleScope.launch { runCatching { Http.call("DELETE", "/api/agent/connectors/$id?kind=$kind") }.onSuccess { refresh() }.onFailure { toast(Net.why(it)) } }
            }.show()
    }
}
