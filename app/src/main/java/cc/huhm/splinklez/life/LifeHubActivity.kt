package cc.huhm.splinklez.life

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import cc.huhm.splinklez.announce.Ui
import cc.huhm.splinklez.extras.header
import cc.huhm.splinklez.extras.rise

/**
 * 生活工具目錄：20 項分組直向排列，點進去開對應頁（番茄鐘為原生，其餘為網站 embed）。
 */
class LifeHubActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ui = Ui(this)
        ui.styleWindow(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.bg) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(20f); setPadding(p, ui.px(14f), p, 0) }
        header(top, ui, "生活", "天氣・交通・防災・日常", "生活工具") { finish() }
        root.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(20f); setPadding(p, ui.px(8f), p, ui.px(80f)) }
        var i = 0
        for (g in LifeCatalog.groups) {
            col.addView(ui.kicker(g, ""), ui.lp(top = if (i == 0) 4f else 18f))
            for (item in LifeCatalog.items.filter { it.group == g }) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val pad = ui.px(10f); setPadding(0, pad, 0, pad) }
                row.addView(ui.text(item.title, 16f, bold = true))
                row.addView(ui.text(item.summary + if (item.needLogin) "　需要登入" else "", 13f, ui.palette.dim), ui.lp(top = 2f))
                row.isClickable = true
                row.isFocusable = true
                row.setOnClickListener { open(item) }
                col.addView(row)
                col.addView(View(this).apply { setBackgroundColor(ui.hair) }, ui.lp(h = ui.px(1f)))
                rise(row, i, ui)
                i++
            }
        }
        root.addView(ScrollView(this).apply { addView(col); isFillViewport = true }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun open(item: LifeItem) {
        val intent = if (item.native) Intent(this, PomodoroActivity::class.java)
        else Intent(this, LifePaneActivity::class.java).putExtra(LifePaneActivity.EXTRA_SLUG, item.slug)
        startActivity(intent)
    }
}
