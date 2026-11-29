package cc.huhm.splinklez.ux

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.ui.Ink
import cc.huhm.splinklez.ui.SpzKicker
import cc.huhm.splinklez.ui.Type
import cc.huhm.splinklez.polish.ClosedNote
import cc.huhm.splinklez.polish.PolishText
import cc.huhm.splinklez.polish.SourceLine
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val Down = Color(0xFF1F7A4D)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayLifeBlock(city: String, data: Map<String, JSONObject?>, cards: Map<String, Boolean>) {
    val chips = remember(city, data, cards) { UxLife.summarize(city, data) { cards[it] != false } }
    if (chips.isEmpty()) return
    val warn = chips.count { it.tone == "warn" }
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        SpzKicker("今日生活", "$city　${if (warn > 0) "$warn 則需要留意" else "目前看起來平穩"}")
        Spacer(Modifier.height(6.dp))
        Text("一眼看交通、停車、YouBike、水庫、油價等重點數字。點下去會捲到對應的卡片。", style = Type.small)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { c ->
                val border = when (c.tone) {
                    "warn" -> Ink.Up.copy(alpha = 0.45f)
                    "ok" -> Down.copy(alpha = 0.4f)
                    else -> Ink.Hair
                }
                Column(
                    Modifier.fillMaxWidth(0.47f).clip(shape).border(1.dp, border, shape).background(Ink.Paper2, shape).padding(10.dp)
                ) {
                    Text(c.label, style = Type.small)
                    Text(c.value, style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        }
        SourceLine("中央氣象署、交通部、相關主管機關公開資料")
    }
}

@Composable
fun OnboardCard() {
    val signedIn = runCatching { Graph.session.session.value != null }.getOrDefault(false)
    if (!signedIn) return
    var open by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        runCatching {
            val j = UxApi.get("/api/me/ux")
            val ob = j.optJSONObject("prefs")?.optJSONObject("onboarding")
            step = ob?.optInt("step") ?: 0
            open = ob?.optBoolean("done") != true
        }
        ready = true
    }
    if (!ready || !open) return
    val titles = listOf("縣市與定位", "通知偏好", "代理人記憶")
    val bodies = listOf(
        "頭版的天氣和生活資訊會依你所在的縣市顯示。打開 App 會立刻定位；允許背景定位後，每小時再更新一次。位置只會模糊到大約 1 公里才送出，伺服器不保存座標。",
        "你可以在設定裡選擇要收到哪些通知，以及晚上安靜的時段。裝了 App 的帳號只會推到手機，不會再推網站。",
        "助理可以記住你交代的事，例如你住哪、在意哪幾檔股票。到設定的資料區可以查看、刪除記憶，或刪除整段對話和整個帳號。",
    )
    Column(
        Modifier.fillMaxWidth().padding(bottom = 16.dp).border(1.dp, Ink.Hair, RoundedCornerShape(10.dp)).padding(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SpzKicker("開始使用", "${titles[step]}　${step + 1}／3")
            Text("略過", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.clickable {
                scope.launch { runCatching { UxApi.send("PATCH", "/api/me/ux", JSONObject().put("onboarding", JSONObject().put("done", true).put("step", step))) }; open = false }
            })
        }
        Spacer(Modifier.height(8.dp))
        Text(bodies[step], style = Type.body)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step > 0) Text("上一步", style = Type.small, modifier = Modifier.clickable { step -= 1 })
            Text(if (step == 2) "完成" else "下一步", style = Type.small.copy(color = Ink.Lacquer, fontWeight = FontWeight.SemiBold), modifier = Modifier.clickable {
                scope.launch {
                    if (step < 2) {
                        step += 1
                        runCatching { UxApi.send("PATCH", "/api/me/ux", JSONObject().put("onboarding", JSONObject().put("done", false).put("step", step))) }
                    } else {
                        runCatching { UxApi.send("PATCH", "/api/me/ux", JSONObject().put("onboarding", JSONObject().put("done", true).put("step", 2))) }
                        open = false
                    }
                }
            })
            if (step == 2) Text("資料與隱私", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.clickable {
                ctx.startActivity(Intent(ctx, PrivacyActivity::class.java))
            })
        }
    }
}

@Composable
fun WatchlistCard() {
    val signedIn = runCatching { Graph.session.session.value != null }.getOrDefault(false)
    if (!signedIn) return
    var items by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf("change") }
    var loading by remember { mutableStateOf(true) }
    suspend fun load(s: String) {
        loading = true
        runCatching { UxApi.get("/api/market/watchlist?sort=$s") }
            .onSuccess { j ->
                val a = j.optJSONArray("items") ?: JSONArray()
                items = List(a.length()) { a.getJSONObject(it) }
                err = null
            }
            .onFailure { err = "關注列表暫時讀不到" }
        loading = false
    }
    LaunchedEffect(sort) { load(sort) }
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SpzKicker("關注個股", "漲紅跌綠")
            ClosedNote()
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("change" to "漲跌", "name" to "名稱", "volume" to "成交量").forEach { (k, l) ->
                val on = sort == k
                Text(
                    l,
                    style = Type.small.copy(color = if (on) Color.White else Ink.Ink2, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                    modifier = Modifier.clip(shape).background(if (on) Ink.Ink else Ink.Paper2).border(1.dp, Ink.Hair, shape).clickable { sort = k }.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            loading && items.isEmpty() -> Text("讀取中…", style = Type.small)
            err != null -> Text(err!!, style = Type.small)
            items.isEmpty() -> Text("還沒有關注的個股。到市場卡片或網站設定裡搜尋代號加進來。", style = Type.small)
            else -> items.forEach { s ->
                val chg = s.optDouble("change", 0.0)
                val tone = if (chg > 0) Ink.Up else if (chg < 0) Down else Ink.Ink2
                val arrow = if (chg > 0) "▲" else if (chg < 0) "▼" else "—"
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${s.optString("code")}  ${s.optString("name")}", style = Type.body, modifier = Modifier.weight(1f))
                    Text(PolishText.fmtNum(s.optDouble("close")), style = Type.body.copy(fontFeatureSettings = "tnum"), modifier = Modifier.padding(end = 8.dp))
                    Text("$arrow ${PolishText.fmtNum(kotlin.math.abs(s.optDouble("pct")))}%", style = Type.body.copy(color = tone, fontFeatureSettings = "tnum"))
                }
            }
        }
        SourceLine("臺灣證券交易所公開資料。非即時報價。")
    }
}
