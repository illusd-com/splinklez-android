package cc.huhm.splinklez.announce

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.extras.WebPane
import cc.huhm.splinklez.extras.header

/** In-app viewer for public site documents (隱私權政策、服務條款). Does not open the system browser. */
class LegalActivity : ComponentActivity() {
    private var pane: WebPane? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "說明" }
        val path = intent.getStringExtra(EXTRA_PATH).orEmpty().ifBlank { "/privacy" }
        val ui = Ui(this)
        ui.styleWindow(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.bg) }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ui.px(20f)
            setPadding(p, ui.px(14f), p, ui.px(4f))
        }
        header(top, ui, "本報", "在 App 裡閱讀", title) { finish() }
        root.addView(top, ui.lp())
        root.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        val p = WebPane(this, ui, signedIn = false)
        pane = p
        root.addView(p, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val sep = if (path.contains("?")) "&" else "?"
        p.load("${BuildConfig.API_BASE}$path${sep}embed=1")
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (p.web.canGoBack()) p.web.goBack() else finish() }
        })
        setContentView(root)
    }

    override fun onDestroy() { pane?.destroy(); super.onDestroy() }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_PATH = "path"

        fun open(ctx: Context, title: String, path: String) {
            ctx.startActivity(
                Intent(ctx, LegalActivity::class.java)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_PATH, path)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
