package cc.huhm.splinklez.newspaper

import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.huhm.splinklez.extras.Net
import cc.huhm.splinklez.ui.Ink
import cc.huhm.splinklez.ui.SpzKicker
import cc.huhm.splinklez.ui.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Native 今日報紙: generate a broadsheet PNG on-device, preview, download, share, regenerate. */
class NewspaperActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NewspaperScreen(onBack = { finish() }) }
    }
}

@Composable
fun NewspaperHomeCard() {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clickable {
        ctx.startActivity(android.content.Intent(ctx, NewspaperActivity::class.java))
    }) {
        Text("今日報紙", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
        Text("把今天的新聞、台股與天氣排成一張黑白頭版圖，可下載或分享。", style = Type.small)
    }
}

@Composable
private fun NewspaperScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val image = bmp ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { NewspaperStore.writeUri(ctx, uri, image) } }
                .onSuccess { msg = "已下載 ${NewspaperCopy.fileName()}" }
                .onFailure { msg = Net.why(it) }
        }
    }

    LaunchedEffect(tick) {
        busy = true
        err = null
        msg = null
        runCatching {
            val issue = NewspaperFetch.load()
            withContext(Dispatchers.Default) { NewspaperRenderer.render(ctx.applicationContext, issue) }
        }.onSuccess { bmp = it; busy = false }
            .onFailure { err = Net.why(it); busy = false }
    }

    Column(Modifier.fillMaxSize().background(Ink.Paper).statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text("← 返回", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onBack).padding(bottom = 8.dp, end = 12.dp))
        SpzKicker("本報", "今日報紙")
        Spacer(Modifier.height(8.dp))
        Text("原生繪製的黑白頭版圖，不是網頁。雙指可放大。", style = Type.small)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            Action("下載 PNG", enabled = bmp != null && !busy) {
                val image = bmp ?: return@Action
                scope.launch {
                    if (Build.VERSION.SDK_INT >= 29) {
                        runCatching { withContext(Dispatchers.IO) { NewspaperStore.saveMediaStore(ctx, image) } }
                            .onSuccess { msg = "已下載 ${NewspaperCopy.fileName()}" }
                            .onFailure { msg = Net.why(it) }
                    } else {
                        createDoc.launch(NewspaperCopy.fileName())
                    }
                }
            }
            Action("分享圖片", enabled = bmp != null && !busy) {
                val image = bmp ?: return@Action
                scope.launch {
                    runCatching {
                        val f = withContext(Dispatchers.IO) { NewspaperStore.cachePng(ctx, image) }
                        NewspaperStore.share(ctx, f)
                    }.onFailure { msg = Net.why(it) }
                }
            }
            Action("重新產生", enabled = !busy) { tick += 1 }
        }
        msg?.let { Text(it, style = Type.small, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(10.dp))
        when {
            busy && bmp == null -> Text("正在產生今日報紙…", style = Type.small)
            err != null && bmp == null -> {
                Text(err ?: "報紙暫時產生不出來", style = Type.small)
                Text("再試一次", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightIn(min = 48.dp).clickable { tick += 1 }.padding(8.dp))
            }
            bmp != null -> ZoomPreview(bmp!!)
        }
    }
}

@Composable
private fun Action(label: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = Type.small.copy(color = if (enabled) Ink.Lacquer else Ink.Ink2, fontWeight = FontWeight.SemiBold),
        modifier = Modifier.heightIn(min = 48.dp).clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
    )
}

@Composable
private fun ZoomPreview(bmp: Bitmap) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val scroll = rememberScrollState()
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 4f)
                    offset = if (scale <= 1.01f) Offset.Zero else offset + pan
                }
            }
            .verticalScroll(scroll),
    ) {
        Image(
            bmp.asImageBitmap(),
            contentDescription = "今日報紙頭版",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
