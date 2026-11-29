package cc.huhm.splinklez.ux

import org.json.JSONObject

data class LifeChip(val id: String, val label: String, val value: String, val tone: String)

object UxLife {
    val CIVIC_IDS = listOf(
        "warnings", "closures", "air", "outage", "reservoir", "oil", "fx", "invoice",
        "traffic", "freeway", "youbike", "parking", "trash", "medical", "holidays", "produce", "almanac",
    )
    val HOME_IDS = listOf(
        "weather", "market", "news",
    ) + CIVIC_IDS

    fun parseOrder(raw: List<String>?): List<String> {
        val seen = mutableSetOf<String>()
        val out = mutableListOf<String>()
        raw?.forEach { id -> if (id in HOME_IDS && seen.add(id)) out += id }
        HOME_IDS.forEach { id -> if (seen.add(id)) out += id }
        return out
    }

    fun parseWatchlist(raw: List<String>?): List<String> {
        val out = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        raw?.forEach { s ->
            val c = s.trim()
            if (c.matches(Regex("^\\d{4}$")) && seen.add(c) && out.size < 20) out += c
        }
        return out
    }

    fun summarize(city: String, data: Map<String, JSONObject?>, isOn: (String) -> Boolean): List<LifeChip> {
        fun box(id: String) = data[id]
        fun failed(d: JSONObject?) = d != null && (d.optBoolean("ok") == false && d.has("ok") || d.optBoolean("unavailable") || d.optString("error").isNotBlank())
        fun arr(d: JSONObject?, key: String) = d?.optJSONArray(key)
        fun count(d: JSONObject?, key: String) = arr(d, key)?.length() ?: 0
        fun num(d: JSONObject?, key: String): Double? = if (d == null || d.isNull(key)) null else d.optDouble(key, Double.NaN).takeIf { !it.isNaN() }

        val out = mutableListOf<LifeChip>()
        box("closures").let { d ->
            if (!isOn("closures") || !data.containsKey("closures")) return@let
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                d.optBoolean("empty") || count(d, "local") == 0 -> "目前沒有" to "ok"
                else -> "${count(d, "local")} 則公告" to "warn"
            }
            out += LifeChip("closures", "停班停課", toneValue.first, toneValue.second)
        }
        box("warnings").let { d ->
            if (!isOn("warnings") || !data.containsKey("warnings")) return@let
            val local = arr(d, "local")
            val first = local?.optJSONObject(0)
            val text = listOf(first?.optString("phenomena").orEmpty(), first?.optString("significance").orEmpty()).filter { it.isNotBlank() }.joinToString("　")
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                (local?.length() ?: 0) == 0 -> "目前沒有" to "ok"
                else -> (text.ifBlank { "${local?.length()} 則" }) to "warn"
            }
            out += LifeChip("warnings", "特報", toneValue.first, toneValue.second)
        }
        box("air").let { d ->
            if (!isOn("air") || !data.containsKey("air")) return@let
            val aqi = d?.optJSONObject("aqi")
            val v = num(aqi, "aqi")
            val level = aqi?.optString("level").orEmpty().ifBlank { aqi?.optString("status").orEmpty() }
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                v == null -> "目前沒有測站資料" to "mute"
                else -> (if (level.isBlank()) "AQI ${v.toInt()}" else "AQI ${v.toInt()}　$level") to if (v >= 100) "warn" else "ok"
            }
            out += LifeChip("air", "空氣品質", toneValue.first, toneValue.second)
        }
        box("outage").let { d ->
            if (!isOn("outage") || !data.containsKey("outage")) return@let
            val n = count(d, "water") + count(d, "power")
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                n == 0 -> "目前沒有" to "ok"
                else -> "$n 則公告" to "warn"
            }
            out += LifeChip("outage", "停電停水", toneValue.first, toneValue.second)
        }
        box("reservoir").let { d ->
            if (!isOn("reservoir") || !data.containsKey("reservoir")) return@let
            val items = arr(d, "items")
            val pcts = (0 until (items?.length() ?: 0)).mapNotNull { num(items?.optJSONObject(it), "percent") }
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                pcts.isEmpty() -> "目前沒有資料" to "mute"
                else -> {
                    val avg = (pcts.sum() / pcts.size).toInt()
                    "附近平均 $avg%" to if (avg < 40) "warn" else "ok"
                }
            }
            out += LifeChip("reservoir", "水庫", toneValue.first, toneValue.second)
        }
        box("oil").let { d ->
            if (!isOn("oil") || !data.containsKey("oil")) return@let
            val items = arr(d, "items")
            val prefer = (0 until (items?.length() ?: 0)).map { items!!.optJSONObject(it) }.firstOrNull { it.optString("name").contains("92") }
                ?: items?.optJSONObject(0)
            val p = num(prefer, "price")
            val name = prefer?.optString("name").orEmpty().replace("汽油", "").trim()
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                prefer == null -> "目前沒有資料" to "mute"
                p != null -> "$name $p 元" to "ok"
                else -> name to "ok"
            }
            out += LifeChip("oil", "油價", toneValue.first, toneValue.second)
        }
        box("youbike").let { d ->
            if (!isOn("youbike") || !data.containsKey("youbike")) return@let
            val stations = arr(d, "stations")
            var bikes = 0; var docks = 0
            for (i in 0 until (stations?.length() ?: 0)) {
                bikes += num(stations?.optJSONObject(i), "bikes")?.toInt() ?: 0
                docks += num(stations?.optJSONObject(i), "docks")?.toInt() ?: 0
            }
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                (stations?.length() ?: 0) == 0 -> "附近沒有站點" to "mute"
                else -> "可借 $bikes　可還 $docks" to if (bikes == 0) "warn" else "ok"
            }
            out += LifeChip("youbike", "YouBike", toneValue.first, toneValue.second)
        }
        box("parking").let { d ->
            if (!isOn("parking") || !data.containsKey("parking")) return@let
            val lots = arr(d, "lots")
            val open = (0 until (lots?.length() ?: 0)).mapNotNull { num(lots?.optJSONObject(it), "available") }
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                (lots?.length() ?: 0) == 0 -> "附近沒有場" to "mute"
                open.isEmpty() -> "${lots?.length()} 處" to "ok"
                else -> "剩餘約 ${open.sum().toInt()} 位" to if (open.sum() == 0.0) "warn" else "ok"
            }
            out += LifeChip("parking", "停車場", toneValue.first, toneValue.second)
        }
        box("freeway").let { d ->
            if (!isOn("freeway") || !data.containsKey("freeway")) return@let
            val n = count(d, "rows")
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                n == 0 -> "目前沒有路況" to "ok"
                else -> "$n 則路況" to "warn"
            }
            out += LifeChip("freeway", "國道", toneValue.first, toneValue.second)
        }
        box("fx").let { d ->
            if (!isOn("fx") || !data.containsKey("fx")) return@let
            val rows = arr(d, "rows")
            val usd = (0 until (rows?.length() ?: 0)).map { rows!!.optJSONObject(it) }.firstOrNull {
                val s = it.optString("name") + it.optString("code")
                s.contains("USD") || s.contains("美元")
            }
            val rate = listOf("spotSell", "spotBuy", "spot", "rate").firstNotNullOfOrNull { k -> num(usd, k) }
            val toneValue = when {
                d == null || failed(d) -> "暫時讀不到" to "mute"
                usd == null -> "目前沒有資料" to "mute"
                rate != null -> "$rate 元" to "ok"
                else -> "見詳細" to "ok"
            }
            out += LifeChip("fx", "美元", toneValue.first, toneValue.second)
        }
        return out
    }
}
