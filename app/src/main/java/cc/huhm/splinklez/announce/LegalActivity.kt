package cc.huhm.splinklez.announce

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.util.Linkify
import cc.huhm.splinklez.extras.PageActivity
import cc.huhm.splinklez.extras.rise

/**
 * 隱私權政策與服務條款，內建在 App 裡的原生畫面（不是網頁）。文字與網站 /privacy、/terms 同一份來源。
 */
class LegalActivity : PageActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH).orEmpty()
        val terms = path.startsWith("/terms")
        val title = if (terms) "服務條款" else "隱私權政策"
        val body = frame("本報", "生效日期　" + if (terms) LegalText.TERMS_EFFECTIVE else LegalText.PRIVACY_EFFECTIVE, title)
        val blocks = if (terms) LegalText.terms else LegalText.privacy
        var i = 0
        for (b in blocks) {
            when (b) {
                is LegalBlock.H -> body.add(tv(b.text, 19f, bold = true, serif = true).also { rise(it, i++, ui) }, 22f)
                is LegalBlock.P -> body.add(tv(b.text, 15f).also { Linkify.addLinks(it, Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES); it.setLinkTextColor(ui.palette.accent) }, 8f)
                is LegalBlock.L -> for (it in b.items) body.add(tv("・$it", 15f).also { v -> Linkify.addLinks(v, Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES); v.setLinkTextColor(ui.palette.accent); v.setPadding(ui.px(4f), 0, 0, 0) }, 6f)
            }
        }
        body.add(tv("本頁為 App 內建文字，網站上的最新版在 splinklez.huhm.cc/" + if (terms) "terms" else "privacy", 12f, dim = true), 22f)
    }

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
