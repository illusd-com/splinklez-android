package cc.huhm.splinklez.ux

import android.os.Bundle
import android.app.ActivityOptions
import android.content.Intent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import cc.huhm.splinklez.assistant.AssistantSetupActivity
import cc.huhm.splinklez.auth.GoogleAuth
import cc.huhm.splinklez.polish.ConfirmRow
import cc.huhm.splinklez.polish.SourceLine
import cc.huhm.splinklez.data.Graph
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.announce.openLink
import cc.huhm.splinklez.data.HOME_CARDS
import cc.huhm.splinklez.announce.LegalActivity
import cc.huhm.splinklez.announce.UpdateLogActivity
import cc.huhm.splinklez.extras.Net
import cc.huhm.splinklez.ui.Ink
import cc.huhm.splinklez.ui.SpzKicker
import cc.huhm.splinklez.ui.Type
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import cc.huhm.splinklez.polish.ListMore
import cc.huhm.splinklez.polish.PolishText
import cc.huhm.splinklez.polish.rememberPaged

@Composable
private fun Screen(title: String, kicker: String, onBack: () -> Unit, scroll: ScrollState? = null, content: @Composable () -> Unit) {
    val sc = scroll ?: rememberScrollState()
    Column(Modifier.fillMaxSize().background(Ink.Paper).statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text("← 返回", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onBack).padding(bottom = 8.dp, end = 12.dp))
        SpzKicker(kicker, title)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.weight(1f).verticalScroll(sc)) { content() }
    }
}

class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scope = rememberCoroutineScope()
            var convs by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
            var msg by remember { mutableStateOf<String?>(null) }
            var confirm by remember { mutableStateOf("") }
            var word by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                runCatching { UxApi.get("/api/conversations") }.onSuccess { j ->
                    val a = j.optJSONArray("conversations") ?: JSONArray()
                    convs = List(a.length()) { a.getJSONObject(it) }
                }.onFailure { msg = Net.why(it) }
            }
            Screen("資料與隱私", "刪除對話與帳號", onBack = { finish() }) {
                Text("刪除單一對話、所有對話，或整個帳號。刪除帳號前要輸入「刪除」。", style = Type.body)
                Spacer(Modifier.height(12.dp))
                if (convs.isEmpty()) Text("目前沒有已保存的對話。", style = Type.small)
                convs.forEach { c ->
                    val cid = c.optString("id")
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(c.optString("title").ifBlank { "未命名的對話" }, style = Type.body, modifier = Modifier.weight(1f).padding(end = 8.dp))
                            if (confirm != "c:$cid") Text("刪除", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { confirm = "c:$cid" }.padding(8.dp))
                        }
                        if (confirm == "c:$cid") {
                            ConfirmRow(cc.huhm.splinklez.polish.PolishText.Confirm.deleteOneConversation, confirm = "確定刪除", onYes = {
                                scope.launch {
                                    runCatching { UxApi.send("DELETE", "/api/conversations/$cid") }
                                        .onSuccess { convs = convs.filter { it.optString("id") != cid }; confirm = ""; msg = "已刪除這段對話" }
                                        .onFailure { msg = Net.why(it) }
                                }
                            }, onNo = { confirm = "" })
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("刪除所有對話", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                Text("助理記住的事項不會動。", style = Type.small)
                if (confirm != "all") {
                    Text("刪除全部對話", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).padding(top = 6.dp).clickable { confirm = "all" })
                } else {
                    ConfirmRow(cc.huhm.splinklez.polish.PolishText.Confirm.clearConversations, confirm = "確定清除", onYes = {
                        scope.launch {
                            runCatching { UxApi.send("DELETE", "/api/conversations") }
                                .onSuccess { convs = emptyList(); confirm = ""; msg = "所有對話都已刪除" }
                                .onFailure { msg = Net.why(it) }
                        }
                    }, onNo = { confirm = "" })
                }
                Spacer(Modifier.height(16.dp))
                Text("清除助理的記憶", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                Text("助理記住的偏好全部刪除。", style = Type.small)
                if (confirm != "mem") {
                    Text("清除記憶", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).padding(top = 6.dp).clickable { confirm = "mem" })
                } else {
                    ConfirmRow(cc.huhm.splinklez.polish.PolishText.Confirm.clearMemory, confirm = "確定清除", onYes = {
                        scope.launch {
                            runCatching { UxApi.send("POST", "/api/me/clear", org.json.JSONObject().put("what", "memories")) }
                                .onSuccess { confirm = ""; msg = "助理的記憶已清除" }
                                .onFailure { msg = Net.why(it) }
                        }
                    }, onNo = { confirm = "" })
                }
                Spacer(Modifier.height(16.dp))
                Text("匯出我的資料", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                Text("對話、記憶、設定與社區訊息，存成一個 JSON 檔。", style = Type.small)
                if (confirm != "export") {
                    Text("匯出", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).padding(top = 6.dp).clickable { confirm = "export" })
                } else {
                    ConfirmRow(cc.huhm.splinklez.polish.PolishText.Confirm.exportData, confirm = "匯出", onYes = {
                        scope.launch {
                            runCatching { UxApi.get("/api/me/export") }
                                .onSuccess { j ->
                                    confirm = ""
                                    val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_TEXT, j.toString(2)).putExtra(Intent.EXTRA_SUBJECT, "splinklez-export.json")
                                    startActivity(Intent.createChooser(send, "匯出我的資料"))
                                    msg = "已準備匯出檔"
                                }
                                .onFailure { msg = Net.why(it) }
                        }
                    }, onNo = { confirm = "" })
                }
                Spacer(Modifier.height(16.dp))
                Text("登出", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                Text("只從這支手機登出；也可以一次讓所有裝置失效。", style = Type.small)
                if (confirm != "out" && confirm != "outall") {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Text("登出這支手機", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { confirm = "out" }.padding(8.dp))
                        Text("全部登出", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { confirm = "outall" }.padding(8.dp))
                    }
                } else if (confirm == "out") {
                    ConfirmRow(cc.huhm.splinklez.polish.PolishText.Confirm.logout, confirm = "確定登出", onYes = {
                        scope.launch { GoogleAuth.signOut(this@PrivacyActivity); confirm = ""; finish() }
                    }, onNo = { confirm = "" })
                } else {
                    ConfirmRow(cc.huhm.splinklez.polish.PolishText.Confirm.logoutAll, confirm = "全部登出", onYes = {
                        scope.launch {
                            runCatching { Graph.api.logoutAll() }
                            GoogleAuth.signOut(this@PrivacyActivity)
                            confirm = ""
                            finish()
                        }
                    }, onNo = { confirm = "" })
                }
                Spacer(Modifier.height(20.dp))
                Text("語音助理", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                Text("喚醒詞、預設數位助理，以及叫我時可不可以看螢幕，都在語音設定裡開關。", style = Type.small)
                Text("開啟語音設定", style = Type.body, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { startActivity(Intent(this@PrivacyActivity, AssistantSetupActivity::class.java)) }.padding(vertical = 8.dp))
                Spacer(Modifier.height(20.dp))
                Text("本報與條款", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                Text("隱私權政策、服務條款與更新日誌，都在 App 裡開啟。", style = Type.small)
                Spacer(Modifier.height(6.dp))
                Text("隱私權政策", style = Type.body, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { LegalActivity.open(this@PrivacyActivity, "隱私權政策", "/privacy") }.padding(vertical = 8.dp))
                Text("服務條款", style = Type.body, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { LegalActivity.open(this@PrivacyActivity, "服務條款", "/terms") }.padding(vertical = 8.dp))
                Text("更新日誌", style = Type.body, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { startActivity(Intent(this@PrivacyActivity, UpdateLogActivity::class.java)) }.padding(vertical = 8.dp))
                Text("Splinklez ${cc.huhm.splinklez.BuildConfig.VERSION_NAME}", style = Type.small, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                Spacer(Modifier.height(12.dp))
                Text("刪除帳號", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                Text("會永久刪除帳號、對話、記憶、推播裝置、感測器、連接工具，以及這個帳號在本服務的所有資料，然後登出。同一組 Google 帳號之後可以重新註冊。", style = Type.small)
                Spacer(Modifier.height(8.dp))
                Text("請輸入「刪除」以確認", style = Type.small)
                BasicTextField(
                    value = word,
                    onValueChange = { word = it },
                    textStyle = Type.body,
                    cursorBrush = SolidColor(Ink.Lacquer),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).border(1.dp, Ink.Hair, RoundedCornerShape(6.dp)).padding(8.dp),
                )
                if (word == "刪除") {
                    Text("確定刪除帳號", style = Type.small.copy(color = Ink.Up, fontWeight = FontWeight.SemiBold), modifier = Modifier.clickable {
                        scope.launch {
                            runCatching { UxApi.send("POST", "/api/me/delete", JSONObject().put("confirm", "刪除")) }
                                .onSuccess {
                                    Graph.session.clear()
                                    finish()
                                }
                                .onFailure { msg = Net.why(it) }
                        }
                    })
                }
                msg?.let { Text(it, style = Type.small, modifier = Modifier.padding(top = 10.dp)) }
            }
        }
    }
}

class CardArrangeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scope = rememberCoroutineScope()
            var order by remember { mutableStateOf(UxLife.HOME_IDS) }
            var hidden by remember { mutableStateOf(setOf<String>()) }
            var msg by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(Unit) {
                runCatching { UxApi.get("/api/me/ux") }.onSuccess { j ->
                    val a = j.optJSONObject("prefs")?.optJSONArray("cardOrder")
                    if (a != null) order = UxLife.parseOrder(List(a.length()) { a.optString(it) })
                }
                runCatching { UxApi.get("/api/settings") }.onSuccess { j ->
                    val c = j.optJSONObject("settings")?.optJSONObject("cards")
                    if (c != null) hidden = UxLife.HOME_IDS.filter { c.has(it) && !c.optBoolean(it) }.toSet()
                }
            }
            fun persistOrder(next: List<String>) {
                order = next
                scope.launch { runCatching { UxApi.send("PATCH", "/api/me/ux", JSONObject().put("cardOrder", JSONArray(next))) }.onFailure { msg = Net.why(it) } }
            }
            fun persistCards(id: String, on: Boolean) {
                hidden = if (on) hidden - id else hidden + id
                val o = JSONObject()
                UxLife.HOME_IDS.forEach { k -> o.put(k, k !in hidden) }
                scope.launch { runCatching { UxApi.send("PATCH", "/api/settings", JSONObject().put("cards", o)) }.onFailure { msg = Net.why(it) } }
            }
            Screen("調整卡片", "顯示、隱藏與順序", onBack = { finish() }) {
                Text("可顯示、隱藏，用上下按鈕調整順序，或把常用卡片「置頂」。網站和 App 共用同一組設定。", style = Type.body)
                Spacer(Modifier.height(10.dp))
                order.forEachIndexed { i, id ->
                    val label = HOME_CARDS.firstOrNull { it.id == id }?.label ?: id
                    val on = id !in hidden
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).border(1.dp, if (i == 0) Ink.Lacquer.copy(alpha = 0.4f) else Ink.Hair, RoundedCornerShape(8.dp)).padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${if (on) "" else "（已隱藏）"}$label${if (i == 0) "（置頂）" else ""}", style = Type.body, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (i == 0) "取消置頂" else "常用置頂", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.clickable { persistOrder(if (i == 0) PolishText.unpinToDefault(order, id, UxLife.HOME_IDS) else PolishText.pinFirst(order, id)) }.padding(vertical = 8.dp))
                            if (i > 0) Text("上移", style = Type.small, modifier = Modifier.clickable { persistOrder(order.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) }.padding(vertical = 8.dp))
                            if (i < order.lastIndex) Text("下移", style = Type.small, modifier = Modifier.clickable { persistOrder(order.toMutableList().also { it.add(i + 1, it.removeAt(i)) }) }.padding(vertical = 8.dp))
                            Text(if (on) "隱藏" else "顯示", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.clickable { persistCards(id, !on) }.padding(vertical = 8.dp))
                        }
                    }
                }
                msg?.let { Text(it, style = Type.small, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
    }
}

class NewsDeskActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scope = rememberCoroutineScope()
            var cat by remember { mutableStateOf("news") }
            var q by remember { mutableStateOf("") }
            var draft by remember { mutableStateOf("") }
            var items by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
            var err by remember { mutableStateOf<String?>(null) }
            var saved by remember { mutableStateOf(setOf<String>()) }
            var tab by remember { mutableStateOf("feed") }
            suspend fun loadFeed() {
                val sp = buildString {
                    append("/api/news?category=").append(cat).append("&limit=20")
                    if (q.isNotBlank()) append("&q=").append(Net.enc(q))
                }
                runCatching { UxApi.get(sp) }.onSuccess { j ->
                    val a = j.optJSONArray("items") ?: JSONArray()
                    items = List(a.length()) { a.getJSONObject(it) }
                    err = if (j.optBoolean("unavailable")) "新聞尚未接上" else null
                }.onFailure { err = Net.why(it) }
            }
            suspend fun loadSaved() {
                runCatching { UxApi.get("/api/news/bookmarks") }.onSuccess { j ->
                    val a = j.optJSONArray("items") ?: JSONArray()
                    items = List(a.length()) { a.getJSONObject(it) }
                    saved = items.map { it.optString("id") }.toSet()
                    err = null
                }.onFailure { err = Net.why(it) }
            }
            LaunchedEffect(cat, q, tab) { if (tab == "feed") loadFeed() else loadSaved() }
            LaunchedEffect(Unit) { runCatching { UxApi.get("/api/news/bookmarks") }.onSuccess { j ->
                val a = j.optJSONArray("items") ?: JSONArray()
                saved = List(a.length()) { a.getJSONObject(it).optString("id") }.toSet()
            } }
            val paged = rememberPaged(10)
            val scroll = rememberScrollState()
            val adState = rememberAds() // Splinklez Ads: guests always, accounts only in their first 5 days (decided by the server)
            LaunchedEffect(items) { paged.reset() }
            Screen("新聞", "搜尋、分類與收藏", onBack = { finish() }, scroll = scroll) {
                TwinfoLiveCard()
                Text("今日報紙 →", style = Type.small.copy(color = Ink.Lacquer, fontWeight = FontWeight.SemiBold), modifier = Modifier.heightIn(min = 48.dp).clickable {
                    startActivity(Intent(this@NewsDeskActivity, cc.huhm.splinklez.newspaper.NewspaperActivity::class.java))
                }.padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("最新", style = Type.small.copy(fontWeight = if (tab == "feed") FontWeight.SemiBold else FontWeight.Normal, color = Ink.Lacquer), modifier = Modifier.clickable { tab = "feed" })
                    Text("收藏", style = Type.small.copy(fontWeight = if (tab == "saved") FontWeight.SemiBold else FontWeight.Normal, color = Ink.Lacquer), modifier = Modifier.clickable { tab = "saved" })
                }
                if (tab == "feed") {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        BasicTextField(
                            value = draft, onValueChange = { draft = it }, textStyle = Type.body, cursorBrush = SolidColor(Ink.Lacquer),
                            modifier = Modifier.weight(1f).border(1.dp, Ink.Hair, RoundedCornerShape(6.dp)).padding(8.dp),
                        )
                        Text("搜尋", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.clickable { q = draft.trim() })
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("all" to "全部", "news" to "新聞", "tech" to "科技", "history" to "歷史", "other" to "其他").forEach { (id, label) ->
                            Text(label, style = Type.small.copy(fontWeight = if (cat == id) FontWeight.SemiBold else FontWeight.Normal), modifier = Modifier.clickable { cat = id })
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (err != null) Text(err!!, style = Type.small)
                else if (items.isEmpty()) Text(if (tab == "saved") "還沒有收藏的新聞。" else if (q.isNotBlank()) "找不到相符的新聞。" else "目前沒有新聞。", style = Type.small)
                val page = paged.of(items)
                page.shown.forEachIndexed { idx, n ->
                    val id = n.optString("id")
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable {
                        val go = Intent(this@NewsDeskActivity, NewsArticleActivity::class.java).putExtra(NewsArticleActivity.EXTRA_ID, id)
                        startActivity(go, ActivityOptions.makeCustomAnimation(this@NewsDeskActivity, android.R.anim.fade_in, android.R.anim.fade_out).toBundle())
                    }) {
                        Text(n.optString("title"), style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                        if (n.optString("summary").isNotBlank()) Text(n.optString("summary"), style = Type.small, maxLines = 3)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                            val on = id in saved
                            Text(if (on) "已收藏" else "收藏", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.clickable {
                                scope.launch {
                                    runCatching {
                                        if (on) UxApi.send("DELETE", "/api/news/bookmarks/$id")
                                        else UxApi.send("POST", "/api/news/bookmarks", JSONObject().put("id", id).put("title", n.optString("title")).put("summary", n.optString("summary")))
                                    }.onSuccess { saved = if (on) saved - id else saved + id; if (tab == "saved") loadSaved() }
                                }
                            })
                            if (n.optString("link").isNotBlank()) Text("原始來源", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.clickable { openLink(this@NewsDeskActivity, n.optString("link")) })
                        }
                    }
                    if (tab == "feed") FeedAd(adState, idx)
                }
                ListMore(hasMore = page.hasMore, showTop = scroll.value > 200 || page.shown.size > 10, onMore = paged.loadMore, onTop = { scope.launch { scroll.animateScrollTo(0) } })
                SourceLine("Taiwan INFO。資料由 Taiwan INFO 提供，非本報採訪。")
            }
        }
    }
}

