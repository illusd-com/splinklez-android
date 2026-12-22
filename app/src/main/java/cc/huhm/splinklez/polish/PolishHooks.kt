package cc.huhm.splinklez.polish

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import cc.huhm.splinklez.HookGuard
import cc.huhm.splinklez.LaunchGuard
import cc.huhm.splinklez.data.IndexRow
import cc.huhm.splinklez.data.Market
import cc.huhm.splinklez.data.WeatherState
import cc.huhm.splinklez.ui.Bubble
import cc.huhm.splinklez.ui.ChatViewModel
import cc.huhm.splinklez.ui.Ink
import cc.huhm.splinklez.ui.Type
import cc.huhm.splinklez.ui.VmRun
import cc.huhm.splinklez.newspaper.NewspaperHomeCard
import cc.huhm.splinklez.ux.TwinfoLiveCard

/**
 * Recovered-JAR hooks (VersionPatch). Signatures must stay in sync with the 1.1.0 bytecode.
 * Ticker replaces MastheadKt.Ticker so the 頭版跑馬燈 is unique, pausable, and marked 收盤・非即時.
 *
 * 1.5.5: [basicMarquee] is a 1.5.0 first-frame Compose Foundation API. It is gated off until
 * Samsung Android 17 launch crashes are confirmed fixed; the static line still shows 收盤・非即時.
 */
internal object PolishFlags {
    const val TICKER_MARQUEE = false
}

@Composable
fun SpzTicker(market: Market?, modifier: Modifier?, dark: Boolean) {
    // Recovered MastheadKt.Ticker is a Compose function with a default modifier.
    // Callers that omit it pass null plus a $default bit; the original body
    // coalesced that to Modifier. The 1.5.0 hook replaced the body and forwarded
    // the raw (nullable) argument, which NPEd on Samsung S24+ / SDK 37
    // (1.5.8: "進入首頁一秒後閃退", stack at SpzTicker parameter modifier).
    if (LaunchGuard.isSafe) return
    if (market == null) return
    val mod = modifier ?: Modifier
    if (!HookGuard.on(HookGuard.TICKER)) {
        // Kill-switch fallback: one plain line, no state, no clickable.
        Text("證交所 ${market.date}　${PolishText.CLOSED_NOTE}", style = Type.kicker.copy(color = Ink.Ink2), modifier = mod.padding(vertical = 6.dp))
        return
    }
    val rows = remember(market) { runCatching { PolishText.uniqueBy(market.indices) { it.name } }.getOrDefault(emptyList()) }
    if (rows.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    val reducedMotion = Motion.reduced(LocalContext.current)
    val ink = if (dark) Ink.Paper else Ink.Ink
    val dim = Ink.Ink2
    Column(mod.fillMaxWidth().padding(vertical = 6.dp)) {
        Text("證交所 ${market.date}　${PolishText.CLOSED_NOTE}", style = Type.kicker.copy(color = dim), modifier = Modifier.semantics { contentDescription = "證交所收盤，不是即時報價" })
        if (!expanded) {
            val line = rows.joinToString("　　") { safeIndex(it) }
            val marqueeMod = if (!PolishFlags.TICKER_MARQUEE || reducedMotion || paused) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE)
            Text(
                line,
                style = Type.small.copy(color = ink, fontFamily = FontFamily.Monospace),
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(marqueeMod)
                    .clickable {
                        if (!expanded && !paused) paused = true else expanded = true
                    }
                    .padding(vertical = 8.dp)
                    .semantics { contentDescription = "台股跑馬燈，點一下暫停，再點展開" },
            )
            if (paused && !expanded) {
                Text("已暫停　點文字展開，或再點一次繼續捲動", style = Type.small.copy(color = dim), modifier = Modifier.clickable { paused = false }.padding(bottom = 2.dp))
            }
        } else {
            rows.forEach { r ->
                Text(safeIndex(r), style = Type.small.copy(color = ink, fontFamily = FontFamily.Monospace), modifier = Modifier.padding(vertical = 2.dp))
            }
            Text("收合", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { expanded = false; paused = false }.padding(8.dp))
        }
    }
}

private fun safeIndex(r: IndexRow): String = runCatching { formatIndex(r) }.getOrDefault(r.name)

private fun formatIndex(r: IndexRow): String {
    val arrow = if (r.change > 0) "▲" else if (r.change < 0) "▼" else "—"
    val short = if (r.name == "發行量加權股價指數") "加權指數" else r.name
    return "$short ${PolishText.fmtNum(r.close)} $arrow ${PolishText.fmtNum(kotlin.math.abs(r.pct))}%"
}

/** Prepended to the recovered WeatherPanel so 頭版天氣 shows a last-updated clock. */
@Composable
fun SpzWeatherStamp(city: String?, state: WeatherState?) {
    if (LaunchGuard.isSafe) return
    // Recovered WeatherPanel can pass a null state on the first frame; a non-null
    // Kotlin param would crash the whole app (1.5.1: "打不開").
    if (!HookGuard.on(HookGuard.WEATHER)) return
    if (state !is WeatherState.Ok) return
    val at = remember(state.report) { runCatching { PolishText.clockNow() }.getOrNull() }
    val clock = at?.let { runCatching { PolishText.lastUpdatedClock(it) }.getOrNull() } ?: return
    LastUpdatedText(null, extra = "$clock　約每十分鐘更新，不是即時觀測")
}

/** Bound from the recovered ChatScreen so fail rows can resend the last question. */
object AgentRetry {
    @Volatile var chat: ChatViewModel? = null
}

/**
 * Not a @Composable: ChatScreen's startDefaults region can skipToGroupEnd, so
 * emitting a DisposableEffect at attach-time (or during defaults) crashes Compose.
 * A plain assignment is safe even if the composition is about to be skipped.
 */
fun SpzChatBind(vm: ChatViewModel?) {
    if (vm != null && HookGuard.on(HookGuard.CHAT_BIND)) AgentRetry.chat = vm
}

@Composable
fun SpzMessageFail(bubble: Bubble?) {
    if (LaunchGuard.isSafe) return
    if (bubble == null || !HookGuard.on(HookGuard.MESSAGE_FAIL)) return
    var ignore by remember(bubble.id) { mutableStateOf(false) }
    val err = bubble.error
    if (ignore || err.isNullOrBlank()) return
    val view = LocalView.current
    ToolFailRow(err, onRetry = {
        Motion.haptic(view, true)
        val vm = AgentRetry.chat
        val last = vm?.bubbles?.value?.lastOrNull { it.role == "user" }?.text
        if (!last.isNullOrBlank()) vm?.send(last)
    }, onIgnore = { ignore = true })
}

@Composable
fun SpzVmFail(run: VmRun?) {
    if (LaunchGuard.isSafe) return
    if (run == null || !HookGuard.on(HookGuard.VM_FAIL)) return
    var ignore by remember(run.step, run.name) { mutableStateOf(false) }
    if (ignore || !run.done || run.ok) return
    val raw = run.error.orEmpty().ifBlank { run.stderr.orEmpty() }.ifBlank { "VM 執行失敗" }
    ToolFailRow(raw, onRetry = {
        val vm = AgentRetry.chat
        val last = vm?.bubbles?.value?.lastOrNull { it.role == "user" }?.text
        if (!last.isNullOrBlank()) vm?.send(last)
    }, onIgnore = { ignore = true })
}

/** First child of the recovered NewsPanel: Taiwan INFO livestream, server-driven via /api/live.
 *  Always emits a single Column so the hook cannot leave NewsPanel with a broken slot table.
 *  TwinfoLiveCard itself must not throw; Compose forbids try/catch around composable calls. */
@Composable
fun SpzNewsLive() {
    // Always emit a single Column so the hook cannot leave NewsPanel with a broken slot table.
    Column(Modifier.fillMaxWidth()) {
        if (!LaunchGuard.isSafe && HookGuard.on(HookGuard.NEWS_LIVE)) TwinfoLiveCard()
        if (!LaunchGuard.isSafe) NewspaperHomeCard()
    }
}
