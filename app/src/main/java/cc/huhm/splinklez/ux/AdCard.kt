package cc.huhm.splinklez.ux

import android.graphics.BitmapFactory
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.huhm.splinklez.announce.openLink
import cc.huhm.splinklez.extras.Net
import cc.huhm.splinklez.ui.Ink
import cc.huhm.splinklez.ui.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

data class AdItem(val id: String, val title: String, val body: String, val image: String?, val url: String)

/** What /api/ads said for this visitor. [ads] is empty for ad-free accounts, so nothing is drawn. */
data class AdState(val adFree: Boolean, val note: String?, val ads: List<AdItem>)

/** Pure placement rules (unit-tested). */
object AdLogic {
    /** After the 3rd news item, then every 8 items. Returns the ad slot number, or null for no ad after this item. */
    fun slotAfter(index: Int): Int? = if (index >= 2 && (index - 2) % 8 == 0) (index - 2) / 8 else null

    /** Quake, typhoon and warning stories never get an ad beside them. */
    private val safety = Regex("地震|海嘯|颱風|豪雨|特報|警報|警示|災|疏散|避難|停班停課|土石流|火山|核電|核災|核能|緊急")
    fun isSafetyTopic(text: String): Boolean = safety.containsMatchIn(text)
}

/** Splinklez Ads client: one shared request (cached for a minute), counters are fire-and-forget aggregates. */
object AdsApi {
    private var cache: AdState? = null
    private var at = 0L

    suspend fun load(): AdState? {
        val c = cache
        if (c != null && System.currentTimeMillis() - at < 60_000) return c
        // The Bearer token (if signed in) is attached by UxApi; the server alone decides who is ad-free.
        val j = runCatching { UxApi.get("/api/ads") }.getOrNull() ?: return null
        val a = j.optJSONArray("ads")
        val ads = List(a?.length() ?: 0) { i ->
            val o = a!!.getJSONObject(i)
            AdItem(o.optString("id"), o.optString("title"), o.optString("body"), o.optString("image").takeIf { it.isNotBlank() && it != "null" }, o.optString("url"))
        }.filter { it.id.isNotBlank() && it.title.isNotBlank() && it.url.startsWith("https://") }
        val st = AdState(j.optBoolean("ad_free"), j.optString("note").takeIf { it.isNotBlank() && it != "null" }, ads)
        cache = st
        at = System.currentTimeMillis()
        return st
    }

    suspend fun view(id: String) {
        runCatching { UxApi.send("POST", "/api/ads/view", JSONObject().put("id", id)) }
    }
}

private suspend fun loadAdImage(url: String): androidx.compose.ui.graphics.ImageBitmap? = withContext(Dispatchers.IO) {
    if (!url.startsWith("https://")) return@withContext null
    val bytes = Net.http.newCall(Request.Builder().url(url).header("user-agent", Net.ua).build()).execute().use { if (it.isSuccessful) it.body?.bytes() else null } ?: return@withContext null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 480) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

/**
 * A clearly labelled 廣告 card, native (no WebView). Tapping opens the system browser through an Intent.
 * The contents are hidden from screen readers and read-aloud (they only hear 「廣告」), and the impression is counted
 * once, when the card is actually on screen.
 */
@Composable
fun AdCardView(ad: AdItem, note: String?, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val screenH = ctx.resources.displayMetrics.heightPixels
    var seen by remember(ad.id) { mutableStateOf(false) }
    LaunchedEffect(seen) { if (seen) AdsApi.view(ad.id) }
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, ad.image) { value = ad.image?.let { runCatching { loadAdImage(it) }.getOrNull() } }
    val appear by animateFloatAsState(1f, tween(520, easing = FastOutSlowInEasing), label = "ad-in")
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .alpha(appear)
            .clip(shape)
            .background(Ink.Paper2, shape)
            .border(1.dp, Ink.Hair, shape)
            .drawBehind { drawRect(Ink.Lacquer, Offset.Zero, Size(3.dp.toPx(), size.height * appear)) }
            .onGloballyPositioned { c -> if (!seen) { val b = c.boundsInWindow(); if (b.height > 0f && b.top >= 0f && b.bottom <= screenH) seen = true } }
            .clickable(onClickLabel = "開啟廣告連結") { openLink(ctx, ad.url) }
            .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
            .clearAndSetSemantics { contentDescription = "廣告" },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("廣告", style = Type.small.copy(color = Ink.Ink, fontWeight = FontWeight.Bold), modifier = Modifier.border(1.dp, Ink.Ink, RoundedCornerShape(2.dp)).padding(horizontal = 5.dp))
            Text("Splinklez Ads", style = Type.small.copy(color = Ink.Ink2))
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(3.dp)).background(Ink.Hair), contentAlignment = Alignment.Center) {
                val b = bmp
                if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp))
                else Text(ad.title.take(1), style = Type.serifBody.copy(color = Ink.Lacquer, fontWeight = FontWeight.Bold))
            }
            Column(Modifier.padding(start = 12.dp)) {
                Text(ad.title, style = Type.serifBody.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
                Text(ad.body, style = Type.small.copy(color = Ink.Ink2), maxLines = 2)
            }
        }
        if (!note.isNullOrBlank()) Text(note, style = Type.small.copy(color = Ink.Ink2), modifier = Modifier.padding(top = 8.dp))
    }
}

/** Loads the ad state once per screen. */
@Composable
fun rememberAds(): AdState? {
    val st by produceState<AdState?>(null) { value = AdsApi.load() }
    return st
}

/** The ad to draw after news item [index], or nothing at all when there is none (no empty box). */
@Composable
fun FeedAd(state: AdState?, index: Int) {
    val s = state ?: return
    val slot = AdLogic.slotAfter(index) ?: return
    if (s.ads.isEmpty()) return
    AdCardView(s.ads[slot % s.ads.size], s.note)
}

/** Bottom-of-article card (skipped for safety stories). */
@Composable
fun ArticleAd(state: AdState?, articleText: String) {
    val s = state ?: return
    if (s.ads.isEmpty() || AdLogic.isSafetyTopic(articleText)) return
    AdCardView(s.ads[0], s.note)
}
