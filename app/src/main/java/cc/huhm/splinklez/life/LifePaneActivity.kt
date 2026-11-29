package cc.huhm.splinklez.life

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.announce.Ui
import cc.huhm.splinklez.extras.WebPane
import cc.huhm.splinklez.extras.header

/**
 * 以登入 Cookie 開啟網站 /life/{slug}?embed=1。支援檔案／相機選擇（發票 QR 圖片）。
 */
class LifePaneActivity : ComponentActivity() {
    private var filePath: ValueCallback<Array<Uri>>? = null
    private lateinit var pane: WebPane

    private val pick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uris = if (res.resultCode == Activity.RESULT_OK) {
            val d = res.data
            when {
                d?.clipData != null -> Array(d.clipData!!.itemCount) { i -> d.clipData!!.getItemAt(i).uri }
                d?.data != null -> arrayOf(d.data!!)
                else -> emptyArray()
            }
        } else emptyArray()
        filePath?.onReceiveValue(uris)
        filePath = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val slug = intent.getStringExtra(EXTRA_SLUG).orEmpty()
        val item = LifeCatalog.get(slug)
        if (item == null) { finish(); return }
        val ui = Ui(this)
        ui.styleWindow(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.bg) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(20f); setPadding(p, ui.px(14f), p, 0) }
        header(top, ui, "生活", item.group, item.title) { finish() }
        root.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        pane = WebPane(this, ui, signedIn = true)
        pane.web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?,
            ): Boolean {
                filePath?.onReceiveValue(null)
                filePath = filePathCallback
                val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
                return try {
                    pick.launch(Intent.createChooser(intent, "選擇圖片"))
                    true
                } catch (_: Exception) {
                    filePath = null
                    false
                }
            }
        }
        root.addView(pane, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        val url = BuildConfig.API_BASE.trimEnd('/') + "/life/" + slug + "?embed=1"
        pane.load(url)
    }

    override fun onDestroy() {
        if (::pane.isInitialized) pane.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SLUG = "slug"
    }
}
