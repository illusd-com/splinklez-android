package cc.huhm.splinklez.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cc.huhm.splinklez.data.Memories
import cc.huhm.splinklez.data.Memory
import cc.huhm.splinklez.extras.Net
import cc.huhm.splinklez.polish.ConfirmRow
import cc.huhm.splinklez.polish.PolishText
import cc.huhm.splinklez.ux.UxApi
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Replaces the recovered MemoriesScreen (same name and signature) so the 記事本 tab
 * can edit and delete a memory inline, with a live preview and a clear confirm.
 * AppRoot and the agent 記憶 tab call MemoriesScreen() with a null vm and the
 * Compose default bit set, so the ViewModel must be created here via viewModel().
 */
@Composable
fun MemoriesScreen(vm: MemoriesViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val clearing by vm.clearing.collectAsState()
    val deleting by vm.deleting.collectAsState()
    val error by vm.error.collectAsState()
    var confirmAll by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text("它記得的事", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
        Text("在這裡可以直接改內容或刪掉一筆。改的時候下面會立刻預覽助理之後會看到的句子。", style = Type.small, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        when (val s = state) {
            is Load.Loading -> Text("讀取中…", style = Type.small)
            is Load.Failed -> {
                Text(s.message.ifBlank { "讀不到記憶" }, style = Type.small)
                Text("再試一次", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { vm.refresh() }.padding(8.dp))
            }
            is Load.Ok<*> -> {
                val mem = s.data as Memories
                if (!mem.persisted) Text("記憶還沒接上資料庫，關掉 App 後可能不會留下。", style = Type.small)
                if (mem.items.isEmpty()) Text("目前沒有記憶。", style = Type.small)
                mem.items.forEach { item ->
                    MemoryRow(
                        item = item,
                        deleting = item.id in deleting,
                        onSave = { text ->
                            scope.launch {
                                runCatching { UxApi.send("PATCH", "/api/memories", JSONObject().put("id", item.id).put("content", text.take(2000))) }
                                    .onSuccess { vm.refresh() }
                                    .onFailure { vm.error.value = Net.why(it) }
                            }
                        },
                        onDelete = { vm.delete(item) },
                    )
                }
                Spacer(Modifier.height(16.dp))
                if (!confirmAll) {
                    Text(
                        if (clearing) "清除中…" else "清除全部記憶",
                        style = Type.small.copy(color = Ink.Lacquer),
                        modifier = Modifier.heightIn(min = 48.dp).clickable(enabled = !clearing) { confirmAll = true }.padding(8.dp),
                    )
                } else {
                    ConfirmRow(PolishText.Confirm.clearMemory, confirm = "確定清除", onYes = { confirmAll = false; vm.deleteAll() }, onNo = { confirmAll = false })
                }
            }
            else -> {}
        }
        error?.takeIf { it.isNotBlank() }?.let { Text(it, style = Type.small, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
private fun MemoryRow(item: Memory, deleting: Boolean, onSave: (String) -> Unit, onDelete: () -> Unit) {
    var editing by remember(item.id) { mutableStateOf(false) }
    var draft by remember(item.id, item.content) { mutableStateOf(item.content) }
    var confirmDel by remember(item.id) { mutableStateOf(false) }
    val date = remember(item.createdAt) {
        DateTimeFormatter.ofPattern("yyyy/M/d 記下").withZone(ZoneId.of("Asia/Taipei")).format(Instant.ofEpochMilli(item.createdAt))
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).border(1.dp, Ink.Hair, RoundedCornerShape(8.dp)).padding(12.dp)) {
        Text(date, style = Type.kicker.copy(color = Ink.Ink2))
        if (editing) {
            BasicTextField(
                value = draft,
                onValueChange = { if (it.length <= 2000) draft = it },
                textStyle = Type.body,
                cursorBrush = SolidColor(Ink.Lacquer),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).border(1.dp, Ink.Hair, RoundedCornerShape(6.dp)).padding(8.dp),
            )
            Text("預覽", style = Type.kicker.copy(color = Ink.Ink2), modifier = Modifier.padding(top = 4.dp))
            Text(draft.ifBlank { "（空白，儲存後這筆會變成空的）" }, style = Type.serifBody)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
                Text("儲存", style = Type.small.copy(color = Ink.Lacquer, fontWeight = FontWeight.SemiBold), modifier = Modifier.heightIn(min = 48.dp).clickable { onSave(draft.trim()); editing = false }.padding(8.dp))
                Text("取消", style = Type.small, modifier = Modifier.heightIn(min = 48.dp).clickable { draft = item.content; editing = false }.padding(8.dp))
            }
        } else {
            Text(item.content, style = Type.serifBody, modifier = Modifier.padding(top = 4.dp))
            if (!confirmDel) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Text("編輯", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { editing = true }.padding(8.dp))
                    Text(if (deleting) "刪除中…" else "刪除", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable(enabled = !deleting) { confirmDel = true }.padding(8.dp))
                }
            } else {
                ConfirmRow("刪掉之後助理就不會再記得這句。確定刪除？", confirm = "確定刪除", onYes = { confirmDel = false; onDelete() }, onNo = { confirmDel = false })
            }
        }
    }
}
