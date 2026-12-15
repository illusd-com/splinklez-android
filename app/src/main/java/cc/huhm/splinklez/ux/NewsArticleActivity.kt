package cc.huhm.splinklez.ux

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.huhm.splinklez.announce.openLink
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.data.NewsArticle
import cc.huhm.splinklez.extras.Net
import kotlinx.coroutines.launch
import cc.huhm.splinklez.polish.SourceLine
import cc.huhm.splinklez.ui.Ink
import cc.huhm.splinklez.ui.SpzKicker
import cc.huhm.splinklez.ui.Type

/** In-app news article with 中英對照 and a smooth return to the list. */
class NewsArticleActivity : ComponentActivity() {
    companion object { const val EXTRA_ID = "news_id" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(EXTRA_ID).orEmpty()
        setContent {
            var art by remember { mutableStateOf<NewsArticle?>(null) }
            var err by remember { mutableStateOf<String?>(null) }
            var tick by remember { mutableStateOf(0) }
            var bilingual by remember { mutableStateOf(true) }
            val scroll = rememberScrollState()
            val scope = rememberCoroutineScope()
            val adState = rememberAds()
            LaunchedEffect(id, tick) {
                if (id.isBlank()) { err = "這則新聞暫時讀不到"; return@LaunchedEffect }
                runCatching { Graph.api.newsArticle(id) }
                    .onSuccess { art = it; err = null }
                    .onFailure { err = Net.why(it) }
            }
            Column(Modifier.fillMaxSize().background(Ink.Paper).statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text("← 返回新聞", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { finishAfterTransition() }.padding(bottom = 8.dp, end = 12.dp))
                when {
                    err != null && art == null -> {
                        SpzKicker("新聞", "讀不到")
                        Spacer(Modifier.height(12.dp))
                        Text(err ?: "這則新聞暫時讀不到", style = Type.small)
                        Text("再試一次", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable {
                            tick += 1
                        }.padding(8.dp))
                    }
                    art == null -> {
                        SpzKicker("新聞", "讀取中")
                        Spacer(Modifier.height(12.dp))
                        Text("讀取中…", style = Type.small)
                    }
                    else -> {
                        val a = art!!
                        val hasEn = a.segments.any { !it.en.isNullOrBlank() } || !a.contentEn.isNullOrBlank()
                        SpzKicker(a.item.categoryName ?: a.item.category ?: "新聞", a.item.date ?: a.item.publishedAt ?: "")
                        Spacer(Modifier.height(8.dp))
                        Column(Modifier.weight(1f).verticalScroll(scroll)) {
                            Text(a.item.title, style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                            if (hasEn) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                                    Text(if (bilingual) "中英對照" else "只看中文", style = Type.small.copy(color = Ink.Lacquer, fontWeight = FontWeight.SemiBold), modifier = Modifier.heightIn(min = 48.dp).clickable { bilingual = !bilingual }.padding(8.dp))
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            if (a.segments.isNotEmpty()) {
                                a.segments.forEach { seg ->
                                    Text(seg.zh, style = Type.body, modifier = Modifier.padding(bottom = 8.dp))
                                    if (bilingual && !seg.en.isNullOrBlank()) Text(seg.en!!, style = Type.small, modifier = Modifier.padding(bottom = 12.dp))
                                }
                            } else {
                                a.paragraphs.forEach { Text(it, style = Type.body, modifier = Modifier.padding(bottom = 8.dp)) }
                                if (bilingual && !a.contentEn.isNullOrBlank()) Text(a.contentEn!!, style = Type.small, modifier = Modifier.padding(top = 8.dp))
                            }
                            a.item.link?.takeIf { it.isNotBlank() }?.let { url ->
                                Text("查證來源 →", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { openLink(this@NewsArticleActivity, url) }.padding(8.dp))
                            }
                            SourceLine(a.attribution.ifBlank { "Taiwan INFO" })
                            ArticleAd(adState, (a.item.title) + (a.item.categoryName ?: ""))
                            Spacer(Modifier.height(24.dp))
                        }
                        if (scroll.value > 200) {
                            Text("回到頂部", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { scope.launch { scroll.animateScrollTo(0) } }.padding(8.dp))
                        }
                    }
                }
            }
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}
