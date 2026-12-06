package cc.huhm.splinklez.ux

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.huhm.splinklez.extras.Net
import cc.huhm.splinklez.polish.SourceLine
import cc.huhm.splinklez.ui.Ink
import cc.huhm.splinklez.ui.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

data class LiveInfo(
    val live: Boolean,
    val videoId: String?,
    val title: String?,
    val source: String?,
)

/**
 * Server-driven Taiwan INFO livestream block for the 頭版 news area and the news desk.
 * Native only: a thumbnail, the title and a 直播中 dot. Tapping hands the stream to the YouTube app (or the system browser);
 * nothing is played inside Splinklez and no web page is embedded.
 */
@Composable
fun TwinfoLiveCard() {
    var info by remember { mutableStateOf<LiveInfo?>(null) }
    LaunchedEffect(Unit) {
        info = runCatching {
            val j = Net.get("/api/live")
            LiveInfo(
                live = j.optBoolean("live"),
                videoId = j.optString("videoId").let { if (it.isBlank() || it == "null") null else it },
                title = j.optString("title").let { if (it.isBlank() || it == "null") null else it },
                source = j.optString("source").let { if (it.isBlank() || it == "null") null else it },
            )
        }.getOrElse { LiveInfo(false, null, null, null) }
    }
    val cur = info
    val showCard = cur != null && cur.live && !cur.videoId.isNullOrBlank()

    // One root always: no early return (keeps the NewsPanel hook's slot table stable).
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        when {
            cur == null -> {
                Text("Taiwan INFO 直播", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Ink.Hair))
            }
            !showCard -> {
                Text(
                    "目前沒有直播。來源：Taiwan INFO",
                    style = Type.small.copy(color = Ink.Ink2),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> LiveThumb(cur.videoId!!, cur.title)
        }
    }
}

private val LiveRed = Color(0xFFC42B1C)

@Composable
private fun LiveThumb(videoId: String, title: String?) {
    val ctx = LocalContext.current
    val pulse = rememberInfiniteTransition(label = "live-dot")
    val dot by pulse.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dot")
    var bmp by remember(videoId) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(videoId) {
        bmp = runCatching { loadThumb(videoId) }.getOrNull()
    }
    val fade by animateFloatAsState(if (bmp != null) 1f else 0f, tween(380), label = "thumb-fade")
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.985f else 1f, tween(110), label = "press")

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).alpha(dot).clip(CircleShape).background(LiveRed).semantics { contentDescription = "直播中" })
        Spacer(Modifier.width(8.dp))
        Text("直播中", style = Type.kicker.copy(color = LiveRed, fontWeight = FontWeight.Bold))
        Spacer(Modifier.width(8.dp))
        Text("Taiwan INFO 直播", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
    }
    if (!title.isNullOrBlank()) Text(title, style = Type.small, modifier = Modifier.padding(top = 4.dp))
    Box(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .scale(press)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1A1612))
            .semantics { contentDescription = "在 YouTube 開啟 Taiwan INFO 直播" }
            .clickable(interactionSource = src, indication = null) { openYouTube(ctx, videoId) },
        contentAlignment = Alignment.Center,
    ) {
        bmp?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().alpha(fade)) }
        Box(Modifier.size(56.dp).clip(CircleShape).background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(22.dp)) {
                val p = Path().apply { moveTo(size.width * 0.2f, 0f); lineTo(size.width, size.height / 2f); lineTo(size.width * 0.2f, size.height); close() }
                drawPath(p, Color.White)
            }
        }
    }
    SourceLine("Taiwan INFO · 點縮圖會在 YouTube 開啟")
}

private suspend fun loadThumb(videoId: String): androidx.compose.ui.graphics.ImageBitmap? = withContext(Dispatchers.IO) {
    val r = Request.Builder().url("https://i.ytimg.com/vi/$videoId/hqdefault_live.jpg").header("user-agent", Net.ua).build()
    fun fetch(url: String): ByteArray? = Net.http.newCall(Request.Builder().url(url).header("user-agent", Net.ua).build()).execute().use { if (it.isSuccessful) it.body?.bytes() else null }
    val bytes = Net.http.newCall(r).execute().use { if (it.isSuccessful) it.body?.bytes() else null } ?: fetch("https://i.ytimg.com/vi/$videoId/hqdefault.jpg")
    bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
}

/** The YouTube app if it is installed, otherwise the system browser. Never an in-app page. */
private fun openYouTube(ctx: Context, videoId: String) {
    val app = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$videoId")).setPackage("com.google.android.youtube").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { ctx.startActivity(app) }.isSuccess) return
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$videoId")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
