package cc.huhm.splinklez.extras

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import cc.huhm.splinklez.ui.Ink
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cc.huhm.splinklez.announce.openLink
import cc.huhm.splinklez.data.AlertPrefs
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.data.Quake
import cc.huhm.splinklez.ui.short
import cc.huhm.splinklez.ui.SpzHead
import cc.huhm.splinklez.ui.Type
import cc.huhm.splinklez.life.LifeHubActivity
import cc.huhm.splinklez.life.LifePaneActivity
import cc.huhm.splinklez.polish.ListMore
import cc.huhm.splinklez.polish.SourceLine
import cc.huhm.splinklez.polish.rememberPaged

/**
 * Called from the recovered 防災 (AlertsScreen) LazyColumn, right after its typhoon blocks
 * (patched in by recovery/patcher/HookPatch.java). The recovered screen shows nothing when there is no storm;
 * the website says so explicitly, and now the app does too.
 */
fun typhoonEmpty(scope: LazyListScope) {
    if (!cc.huhm.splinklez.HookGuard.on(cc.huhm.splinklez.HookGuard.ALERTS)) return
    scope.item(key = "spz-ty-empty") { TyphoonEmptyNote() }
    scope.item(key = "spz-quakes") { QuakeReports() }
    scope.item(key = "spz-rain-adv") { RainAdvanceRow() }
    scope.item(key = "spz-1.3-tools") { DisasterTools() }
}

/** 1.3.0 entries: typhoon track/strike probability and the shelter/AED/toilet map. Always shown, stacked rows. */
@Composable
private fun DisasterTools() {
    val ctx = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(shown, enter = fadeIn(tween(420)) + expandVertically(tween(420))) {
        Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
            Entry("🌀 颱風路徑潛勢・侵襲機率", "各鄉鎮七級風暴風圈侵襲機率") { ctx.startActivity(Intent(ctx, TyphoonActivity::class.java)) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hair))
            Entry("🧭 防災設施地圖", "最近的避難收容處所、AED、公廁") { ctx.startActivity(Intent(ctx, FacilitiesActivity::class.java)) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hair))
            Entry("急診壅塞", "急救責任醫院等候看診、推床與加護病床") { ctx.startActivity(Intent(ctx, LifePaneActivity::class.java).putExtra(LifePaneActivity.EXTRA_SLUG, "er")) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hair))
            Entry("防災包與緊急聯絡卡", "檢查清單、效期提醒，以及家庭聯絡資料") { ctx.startActivity(Intent(ctx, LifePaneActivity::class.java).putExtra(LifePaneActivity.EXTRA_SLUG, "gobag")) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hair))
            Entry("雷達回波與衛星雲圖", "中央氣象署最新圖層") { ctx.startActivity(Intent(ctx, LifePaneActivity::class.java).putExtra(LifePaneActivity.EXTRA_SLUG, "radar")) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hair))
            Entry("全部生活工具", "登山天氣、垃圾車提醒等 20 項") { ctx.startActivity(Intent(ctx, LifeHubActivity::class.java)) }
        }
    }
}

@Composable
private fun Entry(title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.serifBody)
            Text(sub, style = Type.small)
        }
        Text("→", style = Type.serifBody)
    }
}

@Composable
private fun TyphoonEmptyNote() {
    // 0 loading, 1 none, 2 some (the recovered panel shows them), 3 failed
    var state by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        state = runCatching { Graph.api.typhoons() }.fold({ if (it.isEmpty()) 1 else 2 }, { 3 })
    }
    AnimatedVisibility(state == 1 || state == 3, enter = fadeIn(tween(350)) + expandVertically(tween(400))) {
        Column(Modifier.fillMaxWidth()) {
            SpzHead("‧", "颱風路徑", { Text("中央氣象署", style = Type.kicker) })
            Spacer(Modifier.height(8.dp))
            Text(
                if (state == 3) "颱風資料暫時讀不到，稍後再試。" else "目前西北太平洋沒有中央氣象署發布路徑的熱帶性低氣壓或颱風。",
                style = Type.serifBody,
            )
            Spacer(Modifier.height(14.dp))
        }
    }
}


@Composable
private fun QuakeReports() {
    var rows by remember { mutableStateOf<List<Quake>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { Graph.api.quakes() }.fold({ rows = it; failed = false }, { failed = true })
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        SpzHead("‧", "最近的有感地震", { Text("中央氣象署", style = Type.kicker) })
        Spacer(Modifier.height(8.dp))
        when {
            failed -> Text("地震報告暫時讀不到，稍後再試。", style = Type.serifBody)
            rows == null -> Text("讀取中…", style = Type.small)
            rows.isNullOrEmpty() -> Text("最近沒有有感地震。", style = Type.serifBody)
            else -> {
                val ctx = LocalContext.current
                val paged = rememberPaged(6)
                val page = paged.of(rows.orEmpty())
                page.shown.forEach { q ->
                    val title = buildString {
                        append(short(q.time))
                        if (q.magnitude != null) append("　規模 ${q.magnitude}")
                        if (q.maxIntensity.isNotBlank()) append("　最大震度 ${q.maxIntensity}")
                    }
                    val sub = buildString {
                        append(q.epicenter)
                        if (q.depth != null) append("　深度 ${q.depth} 公里")
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = q.url.isNotBlank()) { if (q.url.isNotBlank()) openLink(ctx, q.url) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = Type.serifBody)
                            if (sub.isNotBlank()) Text(sub, style = Type.small)
                        }
                        if (q.url.isNotBlank()) Text("報告 →", style = Type.small)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hair))
                }
                ListMore(hasMore = page.hasMore, showTop = page.page > 1, onMore = paged.loadMore, onTop = { paged.reset() })
                SourceLine("中央氣象署")
            }
        }
    }
}

@Composable
private fun RainAdvanceRow() {
    var on by remember { mutableStateOf(runCatching { Graph.alerts.prefs.value.rainAdvance }.getOrDefault(false)) }
    var pending by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("縣市預報降雨機率達 70% 時通知你帶傘。預設關閉。") }
    fun apply(next: Boolean) {
        val cur = runCatching { Graph.alerts.prefs.value }.getOrNull() ?: AlertPrefs()
        val v = cur.copy(rainAdvance = next)
        Graph.alerts.save(v)
        on = next
        pending = true
    }
    LaunchedEffect(pending, on) {
        if (!pending) return@LaunchedEffect
        val cur = runCatching { Graph.alerts.prefs.value }.getOrNull() ?: return@LaunchedEffect
        val ok = runCatching { Graph.api.saveAlertPrefs(cur) }.isSuccess
        note = if (ok) (if (on) "已開啟。通知會推到這個裝置（勿擾時段改成靜音）。" else "已關閉下雨前提醒。") else "設定先存在手機裡，等網路好了會再同步。"
        pending = false
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        SpzHead("‧", "下雨前提醒", { Text("可選", style = Type.kicker) })
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().clickable(enabled = !pending) { apply(!on) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (on) "已開啟" else "關閉中", style = Type.serifBody)
                Text(note, style = Type.small)
            }
            Text(if (on) "開" else "關", style = Type.serifBody)
        }
    }
}
