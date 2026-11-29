package cc.huhm.splinklez.polish

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cc.huhm.splinklez.ui.Ink
import cc.huhm.splinklez.ui.Type

@Composable
fun LastUpdatedText(iso: String?, extra: String? = null) {
    val label = PolishText.lastUpdated(iso)
    if (label == null && extra.isNullOrBlank()) return
    Text(
        listOfNotNull(label, extra).joinToString("　"),
        style = Type.small.copy(color = Ink.Ink2),
        modifier = Modifier.padding(top = 6.dp).semantics { contentDescription = listOfNotNull(label, extra).joinToString("，") },
    )
}

@Composable
fun ClosedNote() {
    Text(PolishText.CLOSED_NOTE, style = Type.kicker.copy(color = Ink.Ink2), modifier = Modifier.semantics { contentDescription = "證交所收盤，不是即時報價" })
}

@Composable
fun ConfirmRow(ask: String, confirm: String = "確定", cancel: String = "取消", onYes: () -> Unit, onNo: () -> Unit) {
    val view = LocalView.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(ask, style = Type.small, modifier = Modifier.weight(1f))
        Text(confirm, style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { Motion.haptic(view, true); onYes() }.padding(8.dp))
        Text(cancel, style = Type.small.copy(color = Ink.Ink2), modifier = Modifier.heightIn(min = 48.dp).clickable { onNo() }.padding(8.dp))
    }
}

@Composable
fun ListMore(hasMore: Boolean, showTop: Boolean, onMore: () -> Unit, onTop: () -> Unit) {
    if (!hasMore && !showTop) return
    val view = LocalView.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (hasMore) Text("顯示更多", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { Motion.haptic(view); onMore() }.padding(8.dp))
        if (showTop) Text("回到頂部", style = Type.small.copy(color = Ink.Ink2), modifier = Modifier.heightIn(min = 48.dp).clickable { onTop() }.padding(8.dp))
    }
}

@Composable
fun rememberPaged(size: Int = 10): Paged {
    var page by remember { mutableIntStateOf(1) }
    return Paged(page, size, { page += 1 }, { page = 1 })
}

class Paged(val page: Int, val size: Int, val loadMore: () -> Unit, val reset: () -> Unit) {
    fun <T> of(items: List<T>) = PolishText.pageSlice(items, page, size)
}

@Composable
fun PressScale(pressed: Boolean, content: @Composable (Modifier) -> Unit) {
    val ctx = LocalContext.current
    val reduce = remember(ctx) { Motion.reduced(ctx) }
    val s by animateFloatAsState(if (!reduce && pressed) 0.97f else 1f, tween(Motion.PRESS_MS.toInt()), label = "press")
    content(Modifier.scale(s))
}

@Composable
fun SourceLine(text: String) {
    Text("資料來源：$text", style = Type.small.copy(color = Ink.Ink2), modifier = Modifier.padding(top = 12.dp).fillMaxWidth())
}

@Composable
fun ToolFailRow(message: String, onRetry: () -> Unit, onIgnore: () -> Unit) {
    val view = LocalView.current
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
        Text(PolishText.plainToolError(message), style = Type.small)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("重新執行", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { Motion.haptic(view, true); onRetry() }.padding(8.dp))
            Text("忽略這步", style = Type.small.copy(color = Ink.Ink2), modifier = Modifier.heightIn(min = 48.dp).clickable { onIgnore() }.padding(8.dp))
        }
    }
}
