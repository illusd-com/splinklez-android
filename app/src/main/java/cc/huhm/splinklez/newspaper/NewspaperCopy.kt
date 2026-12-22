package cc.huhm.splinklez.newspaper

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Pure copy helpers for the daily newspaper PNG. No Android types, so unit tests can run on the JVM. */
object NewspaperCopy {
    const val SITE = "https://splinklez.huhm.cc"
    const val PAPER = 0xFFE7E3D7.toInt()
    const val INK = 0xFF171717.toInt()
    const val INK2 = 0xFF3A3A3A.toInt()
    const val INK3 = 0xFF4A4A4A.toInt()
    const val QR_BG = 0xFFF0EDE3.toInt()
    const val WIDTH = 1600
    const val HEIGHT = 2133

    val TAIPEI: ZoneId = ZoneId.of("Asia/Taipei")
    private val WEEK = arrayOf("一", "二", "三", "四", "五", "六", "日")
    private val ISO_DAY = DateTimeFormatter.ISO_LOCAL_DATE
    private val SLASH_DAY = DateTimeFormatter.ofPattern("yyyy/MM/dd")
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")
    private val MDHM = DateTimeFormatter.ofPattern("M/d HH:mm")

    fun now(): ZonedDateTime = ZonedDateTime.now(TAIPEI)

    fun fileName(d: ZonedDateTime = now()): String = "splinklez-newspaper-${d.toLocalDate().format(ISO_DAY)}.png"

    fun rocDate(d: ZonedDateTime = now()): String =
        "中華民國${d.year - 1911}年${d.monthValue}月${d.dayOfMonth}日 星期${WEEK[d.dayOfWeek.value - 1]}"

    fun edition(d: ZonedDateTime = now()): Long =
        maxOf(1L, ChronoUnit.DAYS.between(java.time.LocalDate.of(2026, 11, 12), d.toLocalDate()) + 1)

    fun dateLine(d: ZonedDateTime = now()): String =
        "${rocDate(d)} · ${d.format(SLASH_DAY)} · 第 ${edition(d)} 號 · 台北發行 · 每日免費發行"

    fun clock(d: ZonedDateTime = now()): String = d.format(CLOCK)

    fun leadUrl(id: String?): String {
        val clean = id?.trim().orEmpty()
        return if (clean.isBlank()) "$SITE/" else "$SITE/news/$clean"
    }

    fun siteUrl(): String = "$SITE/"

    fun arrow(change: Double): String = when {
        change > 0 -> "▲"
        change < 0 -> "▼"
        else -> "—"
    }

    fun signed(change: Double, digits: Int = 2): String =
        "${arrow(change)} ${num(kotlin.math.abs(change), digits)}"

    fun pct(p: Double): String = String.format(Locale.TAIWAN, "%.2f%%", kotlin.math.abs(p))

    fun num(x: Double, digits: Int = 2): String {
        if (!x.isFinite()) return "–"
        return String.format(Locale.TAIWAN, "%,.${digits}f", x)
    }

    fun stamp(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        val t = parse(iso) ?: return iso.take(16)
        return t.format(MDHM)
    }

    fun shortCity(city: String): String = city.removeSuffix("市").removeSuffix("縣").ifBlank { city }

    fun clip(s: String, n: Int): String {
        val t = s.trim()
        return if (t.length <= n) t else t.take(n - 1) + "…"
    }

    private fun parse(iso: String): ZonedDateTime? = runCatching {
        val raw = iso.trim().replace(" ", "T")
        when {
            raw.endsWith("Z") || '+' in raw.substringAfter('T', "") ->
                OffsetDateTime.parse(raw).atZoneSameInstant(TAIPEI)
            else -> Instant.parse(raw).atZone(TAIPEI)
        }
    }.recoverCatching {
        java.time.LocalDateTime.parse(iso.trim().replace(" ", "T").take(19)).atZone(TAIPEI)
    }.getOrNull()
}
