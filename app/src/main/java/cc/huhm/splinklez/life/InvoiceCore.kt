package cc.huhm.splinklez.life

/** 與網站 invoice-core 相同的對獎規則，供單元測試與離線輸入使用。 */
data class InvoicePeriod(
    val title: String,
    val special: String?,
    val grand: String?,
    val first: List<String>,
    val sixth: List<String>,
)

data class InvoicePrize(val level: String, val amount: Int)

data class ParsedInvoice(val number: String, val track: String? = null, val rocDate: String? = null)

object InvoiceCore {
    fun parse(raw: String): ParsedInvoice? {
        val s = raw.trim().replace("\\s+".toRegex(), "")
        if (s.isEmpty()) return null
        Regex("^([A-Za-z]{2})(\\d{8})(\\d{7})(\\d{4})").find(s)?.let {
            return ParsedInvoice(it.groupValues[2], it.groupValues[1].uppercase(), it.groupValues[3])
        }
        Regex("^([A-Za-z]{2})[-－]?(\\d{8})$").find(s)?.let {
            return ParsedInvoice(it.groupValues[2], it.groupValues[1].uppercase())
        }
        Regex("(\\d{8})").find(s)?.let { return ParsedInvoice(it.groupValues[1]) }
        return null
    }

    fun match(number: String, period: InvoicePeriod): InvoicePrize? {
        val n = number.filter { it.isDigit() }.takeLast(8)
        if (n.length != 8) return null
        if (period.special == n) return InvoicePrize("特別獎", 10_000_000)
        if (period.grand == n) return InvoicePrize("特獎", 2_000_000)
        for (first in period.first) {
            if (n == first) return InvoicePrize("頭獎", 200_000)
            if (n.takeLast(7) == first.takeLast(7)) return InvoicePrize("二獎", 40_000)
            if (n.takeLast(6) == first.takeLast(6)) return InvoicePrize("三獎", 10_000)
            if (n.takeLast(5) == first.takeLast(5)) return InvoicePrize("四獎", 4_000)
            if (n.takeLast(4) == first.takeLast(4)) return InvoicePrize("五獎", 1_000)
            if (n.takeLast(3) == first.takeLast(3)) return InvoicePrize("六獎", 200)
        }
        for (sixth in period.sixth) {
            val t = sixth.filter { it.isDigit() }.takeLast(3)
            if (t.isNotEmpty() && n.takeLast(3) == t) return InvoicePrize("增開六獎", 200)
        }
        return null
    }
}
