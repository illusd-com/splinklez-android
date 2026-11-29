package cc.huhm.splinklez.assistant

import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.announce.Ui
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.extras.WebPane
import cc.huhm.splinklez.extras.header

/** 代理人行事曆：the website's /agent?tab=calendar page, signed in with the app session cookie. */
class AgentCalendarActivity : ComponentActivity() {
    private var pane: WebPane? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(agentWeb(this, "代理人", "Google 日曆與提醒", "行事曆", "/agent?tab=calendar&embed=1", "請先在 App 登入，才能連接 Google 日曆。") { pane = it })
    }
    override fun onDestroy() { pane?.destroy(); super.onDestroy() }
}

/** 代理人角色：股票觀察員、行程規劃師、防災專員與自訂角色. */
class AgentRolesActivity : ComponentActivity() {
    private var pane: WebPane? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(agentWeb(this, "代理人", "不同提示詞與工具", "角色", "/agent?tab=roles&embed=1", "請先在 App 登入，才能管理代理人角色。") { pane = it })
    }
    override fun onDestroy() { pane?.destroy(); super.onDestroy() }
}

internal fun agentWeb(act: ComponentActivity, kicker: String, rest: String, title: String, path: String, needLogin: String, onPane: (WebPane) -> Unit = {}): LinearLayout {
    val ui = Ui(act)
    ui.styleWindow(act)
    val root = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.bg) }
    val top = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(20f); setPadding(p, ui.px(14f), p, ui.px(4f)) }
    header(top, ui, kicker, rest, title) { act.finish() }
    root.addView(top, ui.lp())
    root.setOnApplyWindowInsetsListener { v, insets ->
        @Suppress("DEPRECATION")
        v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        insets
    }
    if (runCatching { Graph.session.session.value }.getOrNull() == null) {
        top.addView(ui.text(needLogin, 15f, ui.palette.dim), ui.lp(top = 18f))
        return root
    }
    val p = WebPane(act, ui, signedIn = true)
    onPane(p)
    root.addView(p, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    p.load("${BuildConfig.API_BASE}$path")
    act.onBackPressedDispatcher.addCallback(act, object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() { if (p.web.canGoBack()) p.web.goBack() else act.finish() }
    })
    return root
}
