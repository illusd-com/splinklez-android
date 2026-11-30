package cc.huhm.splinklez.ux

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.extras.Net
import cc.huhm.splinklez.polish.SourceLine
import cc.huhm.splinklez.ui.Ink
import cc.huhm.splinklez.ui.Type

private const val TAG = "TwinfoLive"

data class LiveInfo(
    val live: Boolean,
    val videoId: String?,
    val title: String?,
    val source: String?,
)

/** Server-driven Taiwan INFO livestream block for the 頭版 news area and the news desk. */
@Composable
fun TwinfoLiveCard() {
    var info by remember { mutableStateOf<LiveInfo?>(null) }
    var open by remember { mutableStateOf(true) }
    var fullscreen by remember { mutableStateOf(false) }
    var playerFailed by remember { mutableStateOf(false) }
    val player = remember { mutableStateOf<LiveWeb?>(null) }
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
    val showPlayer = !playerFailed && cur != null && cur.live && !cur.videoId.isNullOrBlank()

    // One root always: no early return (keeps the NewsPanel hook's slot table stable).
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        when {
            cur == null -> {
                Text("Taiwan INFO 直播", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold))
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Ink.Hair))
            }
            !showPlayer -> {
                Text(
                    "目前沒有直播。來源：Taiwan INFO",
                    style = Type.small.copy(color = Ink.Ink2),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> {
                BackHandler(enabled = fullscreen) { runCatching { player.value?.exitFullscreen() } }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFC42B1C)).semantics { contentDescription = "直播中" })
                    Spacer(Modifier.width(8.dp))
                    Text("直播中", style = Type.kicker.copy(color = Color(0xFFC42B1C), fontWeight = FontWeight.Bold))
                    Spacer(Modifier.width(8.dp))
                    Text("Taiwan INFO 直播", style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                    Text(if (open) "收合" else "展開", style = Type.small.copy(color = Ink.Lacquer), modifier = Modifier.heightInClickable { open = !open })
                }
                if (!cur.title.isNullOrBlank()) {
                    Text(cur.title!!, style = Type.small, modifier = Modifier.padding(top = 4.dp))
                }
                AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        LiveWebFrame(
                            onFullscreen = { fullscreen = it },
                            holder = player,
                            onFail = { playerFailed = true },
                        )
                    }
                }
                SourceLine("Taiwan INFO · 點播放器才會出聲")
            }
        }
    }
}

private fun Modifier.heightInClickable(onClick: () -> Unit) =
    this.padding(vertical = 8.dp, horizontal = 4.dp).clickable(onClick = onClick)

@Composable
private fun LiveWebFrame(
    onFullscreen: (Boolean) -> Unit,
    holder: androidx.compose.runtime.MutableState<LiveWeb?>,
    onFail: () -> Unit,
) {
    val life = LocalLifecycleOwner.current
    var web by remember { mutableStateOf<LiveWeb?>(null) }
    DisposableEffect(life, web) {
        val w = web
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> runCatching { w?.onLeave() }
                Lifecycle.Event.ON_RESUME -> runCatching { w?.onBack() }
                else -> {}
            }
        }
        life.lifecycle.addObserver(obs)
        onDispose {
            runCatching { life.lifecycle.removeObserver(obs) }
            runCatching { w?.onLeave() }
        }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1A1612))) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                try {
                    LiveWeb(ctx, onFullscreen).also { web = it; holder.value = it; it.loadEmbed() }
                } catch (t: Throwable) {
                    Log.e(TAG, "WebView create failed", t)
                    onFail()
                    FrameLayout(ctx)
                }
            },
            onRelease = { view ->
                val live = view as? LiveWeb
                if (live != null) {
                    runCatching { live.onLeave() }
                    runCatching { live.destroy() }
                    if (web === live) web = null
                    if (holder.value === live) holder.value = null
                }
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private class LiveWeb(ctx: android.content.Context, private val onFullscreen: (Boolean) -> Unit) : FrameLayout(ctx) {
    private val web: WebView = try {
        WebView(ctx)
    } catch (t: Throwable) {
        Log.e(TAG, "WebView constructor failed", t)
        throw t
    }
    private var custom: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null
    private var dead = false

    init {
        addView(web, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        web.setBackgroundColor(0xFF1A1612.toInt())
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = true
        web.settings.userAgentString = web.settings.userAgentString + " " + Net.ua
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val host = request.url.host ?: return true
                val ours = Uri.parse(BuildConfig.API_BASE).host
                if (host == ours) return false
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                val activity = context as? Activity ?: return
                hideCustom()
                custom = view
                customCb = callback
                val decor = activity.window.decorView as ViewGroup
                decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                web.visibility = View.GONE
                onFullscreen(true)
            }
            override fun onHideCustomView() {
                hideCustom()
            }
        }
    }

    val isFullscreen: Boolean get() = custom != null
    fun exitFullscreen() { hideCustom() }

    fun loadEmbed() {
        if (dead) return
        val url = BuildConfig.API_BASE.trimEnd('/') + "/embed/live?embed=1"
        web.loadUrl(url)
    }

    fun destroy() {
        if (dead) return
        hideCustom()
        dead = true
        runCatching { removeView(web) }
        runCatching { web.destroy() }
    }

    fun onLeave() {
        if (dead) return
        hideCustom()
        runCatching {
            web.onPause()
            web.loadUrl("about:blank")
        }
    }

    fun onBack() {
        if (dead) return
        runCatching {
            web.onResume()
            loadEmbed()
        }
    }

    private fun hideCustom() {
        val v = custom ?: run { web.visibility = View.VISIBLE; onFullscreen(false); return }
        (v.parent as? ViewGroup)?.removeView(v)
        custom = null
        runCatching { customCb?.onCustomViewHidden() }
        customCb = null
        web.visibility = View.VISIBLE
        onFullscreen(false)
    }
}
