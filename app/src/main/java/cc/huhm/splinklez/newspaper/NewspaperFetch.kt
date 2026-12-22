package cc.huhm.splinklez.newspaper

import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.data.WeatherState
import cc.huhm.splinklez.extras.Net
import cc.huhm.splinklez.ux.UxApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

/** Pulls the same live news, market and weather the rest of the app already uses. Missing fields stay empty. */
object NewspaperFetch {
    private val WX_CITIES = listOf("臺北市", "新北市", "桃園市", "臺中市", "臺南市", "高雄市", "宜蘭縣", "花蓮縣", "臺東縣", "澎湖縣")

    suspend fun load(): NewspaperIssue = coroutineScope {
        val city = runCatching { Graph.prefs.city }.getOrDefault("臺北市")
        val newsJob = async { runCatching { loadNews() }.getOrDefault(emptyList()) }
        val marketJob = async { runCatching { loadMarket() }.getOrNull() }
        val localJob = async { runCatching { loadWx(city) }.getOrNull() }
        val citiesJob = async { loadCities(city) }
        val news = newsJob.await()
        val lead = news.firstOrNull()?.let { enrich(it) }
        val localWx = localJob.await()
        val cities = citiesJob.await()
        NewspaperIssue(
            city = city,
            lead = lead,
            related = news.getOrNull(1),
            extend = news.getOrNull(2),
            flashes = news.drop(3).take(5),
            focus = news.drop(8).take(3).ifEmpty { news.drop(3).take(3) },
            shorts = news.drop(11).take(6).ifEmpty { news.take(6) },
            market = marketJob.await(),
            localWx = localWx,
            cities = cities,
            weatherNote = if (localWx == null && cities.isEmpty()) "天氣需登入後顯示" else null,
        )
    }

    private suspend fun loadNews(): List<PaperStory> {
        val j = Net.get("/api/news?category=all&limit=20")
        val a = j.optJSONArray("items") ?: JSONArray()
        return List(a.length()) { i -> storyOf(a.getJSONObject(i)) }.filter { it.title.isNotBlank() }
    }

    private suspend fun enrich(s: PaperStory): PaperStory {
        if (s.id.isBlank()) return s
        val art = runCatching { Net.get("/api/news/${Net.enc(s.id)}") }.getOrNull() ?: return s
        val a = art.optJSONObject("article") ?: art
        val body = a.optString("contentZh").ifBlank { a.optString("summary") }.ifBlank { s.summary }
        val sources = strings(a.optJSONArray("sources")).ifEmpty { listOfNotNull(s.source.takeIf { it.isNotBlank() }) }
        return s.copy(body = body, source = sources.joinToString("／").ifBlank { s.source }, summary = a.optString("summary").ifBlank { s.summary })
    }

    private suspend fun loadMarket(): PaperMarket? {
        val j = runCatching { Net.get("/api/market") }.getOrElse {
            val m = Graph.api.market()
            return PaperMarket(
                date = m.date,
                taiex = m.indices.firstOrNull { it.name.contains("加權") }?.let { PaperIndex(it.name, it.close, it.change, it.pct) },
                indices = m.indices.map { PaperIndex(it.name, it.close, it.change, it.pct) },
                stocks = m.topByValue.take(8).map { PaperStock(it.code, it.name, it.close, it.change, it.pct) },
            )
        }
        val indices = objs(j.optJSONArray("indices")).map {
            PaperIndex(it.optString("name"), it.optDouble("close"), it.optDouble("change"), it.optDouble("pct"))
        }
        val stocks = objs(j.optJSONArray("topByValue")).take(8).map {
            PaperStock(it.optString("code"), it.optString("name"), it.optDouble("close"), it.optDouble("change"), it.optDouble("pct"))
        }
        if (indices.isEmpty() && stocks.isEmpty()) return null
        return PaperMarket(j.optString("date"), indices.firstOrNull { it.name.contains("加權") } ?: indices.firstOrNull(), indices, stocks)
    }

    private suspend fun loadCities(home: String): List<PaperWx> = coroutineScope {
        val names = (listOf(home) + WX_CITIES).distinct().take(10)
        names.map { c -> async { runCatching { loadWx(c) }.getOrNull() } }.awaitAll().filterNotNull()
    }

    private suspend fun loadWx(city: String): PaperWx? {
        val state = runCatching { Graph.api.weather(city) }.getOrNull()
        if (state is WeatherState.Ok) {
            val p = state.report.periods.firstOrNull()
            if (p != null) return PaperWx(state.report.city.ifBlank { city }, p.wx, p.minT, p.maxT, p.pop)
        }
        val j = runCatching { UxApi.get("/api/weather?city=${Net.enc(city)}") }.getOrNull()
            ?: runCatching { Graph.api.weatherDetail(city, null) }.getOrNull()
            ?: return null
        return parseWx(city, j)
    }

    internal fun parseWx(city: String, j: JSONObject): PaperWx? {
        val periods = j.optJSONArray("periods") ?: j.optJSONArray("slots")
        val p = periods?.optJSONObject(0)
        val wx = p?.optString("wx").orEmpty().ifBlank { j.optJSONObject("realtime")?.optString("weather").orEmpty() }
        if (wx.isBlank() && p == null) return null
        return PaperWx(
            city = j.optString("city").ifBlank { city },
            wx = wx.ifBlank { "—" },
            minT = intOrNull(p, "minT") ?: intOrNull(j.optJSONObject("realtime"), "temp"),
            maxT = intOrNull(p, "maxT") ?: intOrNull(j.optJSONObject("realtime"), "temp"),
            pop = intOrNull(p, "pop"),
        )
    }

    private fun storyOf(n: JSONObject): PaperStory {
        val sources = strings(n.optJSONArray("sources"))
        return PaperStory(
            id = n.optString("id"),
            title = n.optString("title"),
            summary = n.optString("summary"),
            body = n.optString("summary"),
            source = sources.joinToString("／").ifBlank { n.optString("categoryName").ifBlank { "Taiwan INFO" } },
            stamp = NewspaperCopy.stamp(n.optString("publishedAt").ifBlank { n.optString("date") }),
            category = n.optString("categoryName").ifBlank { n.optString("category") }.ifBlank { "新聞" },
        )
    }

    private fun objs(a: JSONArray?): List<JSONObject> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }

    private fun strings(a: JSONArray?): List<String> =
        if (a == null) emptyList() else List(a.length()) { a.optString(it) }.filter { it.isNotBlank() }

    private fun intOrNull(j: JSONObject?, k: String): Int? {
        if (j == null || !j.has(k) || j.isNull(k)) return null
        val d = j.optDouble(k)
        return if (d.isNaN()) null else d.toInt()
    }
}
