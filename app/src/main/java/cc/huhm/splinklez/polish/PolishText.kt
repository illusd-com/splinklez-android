package cc.huhm.splinklez.polish

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure helpers shared by 1.5.0 polish (times, numbers, pin, paging, errors). */
object PolishText {
    const val CLOSED_NOTE = "收盤・非即時"

    object Confirm {
        const val logout = "只會從這支手機登出，對話和記憶都還在。確定登出？"
        const val logoutAll = "網站和 App 上的登入都會失效，包括這支手機。確定登出所有裝置？"
        const val clearMemory = "助理記住的偏好都會刪掉，而且不能復原。確定清除記憶？"
        const val clearConversations = "所有對話都會刪掉，而且不能復原。確定清除對話？"
        const val exportData = "會匯出一份包含對話、記憶和設定的 JSON 檔。要匯出嗎？"
        const val deleteOneConversation = "這段對話刪掉就找不回來了。確定刪除？"
    }

    private val TPE: ZoneId = ZoneId.of("Asia/Taipei")
    private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun hhmm(iso: String?): String? {
        if (iso.isNullOrBlank()) return null
        val raw = iso.trim().replace(" ", "T")
        val instant = runCatching { OffsetDateTime.parse(raw).toInstant() }
            .recoverCatching { Instant.parse(raw) }
            .getOrNull() ?: return null
        return instant.atZone(TPE).format(HM)
    }

    fun lastUpdated(iso: String?): String? = hhmm(iso)?.let { "最後更新 $it" }

    fun lastUpdatedClock(hhmm: String): String = "最後更新 $hhmm"

    fun clockNow(): String = java.time.ZonedDateTime.now(TPE).format(HM)

    fun fmtNum(x: Double, d: Int = 2): String {
        if (!x.isFinite()) return "–"
        return String.format(Locale.TAIWAN, "%.${d}f", x)
    }

    fun <T> uniqueBy(items: List<T>, key: (T) -> String): List<T> {
        val seen = HashSet<String>()
        val out = ArrayList<T>()
        for (it in items) {
            val k = key(it)
            if (k.isBlank() || !seen.add(k)) continue
            out += it
        }
        return out
    }

    fun <T> pinFirst(order: List<T>, id: T): List<T> {
        val i = order.indexOf(id)
        if (i <= 0) return order.toList()
        val next = order.toMutableList()
        next.removeAt(i)
        next.add(0, id)
        return next
    }

    fun <T> unpinToDefault(order: List<T>, id: T, defaults: List<T>): List<T> {
        val without = order.filter { it != id }.toMutableList()
        if (without.size == order.size) return order.toList()
        val def = defaults.indexOf(id)
        var insert = 0
        if (def > 0) {
            for (i in 0 until def) {
                val at = without.indexOf(defaults[i])
                if (at >= insert) insert = at + 1
            }
        }
        without.add(insert.coerceIn(0, without.size), id)
        return without
    }

    data class Page<T>(val shown: List<T>, val hasMore: Boolean, val page: Int, val pages: Int)

    fun <T> pageSlice(items: List<T>, page: Int, size: Int): Page<T> {
        val safe = size.coerceAtLeast(1)
        val pages = (items.size + safe - 1) / safe
        val p = page.coerceIn(1, pages.coerceAtLeast(1))
        return Page(items.subList(0, (p * safe).coerceAtMost(items.size)), p < pages.coerceAtLeast(1) && p * safe < items.size, p, pages.coerceAtLeast(1))
    }

    fun plainToolError(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return "這一步沒有跑完。可以重新執行，或先忽略這步、看其他回覆。"
        if (s.contains(Regex("timeout|逾時|ETIMEDOUT|timed out", RegexOption.IGNORE_CASE))) return "連線逾時，對方沒有及時回應。"
        if (s.contains(Regex("network|fetch failed|ECONN|網路|ENOTFOUND", RegexOption.IGNORE_CASE))) return "網路好像斷了，等一下再試。"
        if (s.contains(Regex("401|403|未授權|沒有權限|unauthorized|forbidden", RegexOption.IGNORE_CASE))) return "這個工具目前沒有權限，可能要重新連接。"
        if (s.contains(Regex("404|找不到"))) return "找不到要查的資料。"
        val clipped = if (s.length > 80) s.take(80) + "…" else s
        return "這一步失敗了：$clipped"
    }
}
