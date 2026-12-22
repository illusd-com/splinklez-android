package cc.huhm.splinklez.newspaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import cc.huhm.splinklez.R
import java.time.ZonedDateTime
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Draws the vintage broadsheet onto a 1600×2133 ARGB bitmap with Android Canvas. No WebView. */
object NewspaperRenderer {
    fun render(ctx: Context, issue: NewspaperIssue, at: ZonedDateTime = NewspaperCopy.now()): Bitmap {
        val bmp = Bitmap.createBitmap(NewspaperCopy.WIDTH, NewspaperCopy.HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fonts = Fonts(ctx)
        paper(c, at)
        val y = masthead(c, fonts, issue, at)
        val bodyBottom = sections(c, fonts, issue, y)
        financeWeather(c, fonts, issue, bodyBottom)
        footer(c, fonts, issue)
        return bmp
    }

    private class Fonts(ctx: Context) {
        val blackletter: Typeface = ResourcesCompat.getFont(ctx, R.font.unifraktur) ?: Typeface.SERIF
        val serif: Typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        val serifBold: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        val sans: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val sansBold: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val mono: Typeface = ResourcesCompat.getFont(ctx, R.font.plex_mono_regular) ?: Typeface.MONOSPACE
    }

    private fun paper(c: Canvas, at: ZonedDateTime) {
        c.drawColor(NewspaperCopy.PAPER)
        val p = Paint().apply { isAntiAlias = false }
        val rng = Random(at.toLocalDate().toEpochDay())
        repeat(9000) {
            val x = rng.nextInt(NewspaperCopy.WIDTH).toFloat()
            val y = rng.nextInt(NewspaperCopy.HEIGHT).toFloat()
            val v = 210 + rng.nextInt(28)
            p.color = (0xFF shl 24) or (v shl 16) or ((v - 4) shl 8) or (v - 10)
            c.drawPoint(x, y, p)
        }
    }

    private fun masthead(c: Canvas, f: Fonts, issue: NewspaperIssue, at: ZonedDateTime): Float {
        val ink = paint(f.sans, 22f, NewspaperCopy.INK)
        val dim = paint(f.sans, 20f, NewspaperCopy.INK2)
        val box = RectF(48f, 40f, 430f, 168f)
        stroke(c, box, 2f)
        val wx = issue.localWx
        c.drawText("今日氣象  ${issue.city}  ${wx?.wx ?: "—"}", 64f, 78f, ink)
        val temp = if (wx?.minT != null && wx.maxT != null) "${wx.minT}–${wx.maxT}℃" else "—"
        c.drawText("$temp   降雨 ${wx?.pop?.let { "$it%" } ?: "—"}", 64f, 108f, dim)
        val t = issue.market?.taiex
        if (t != null) {
            c.drawText("台股加權  ${NewspaperCopy.num(t.close)}", 64f, 142f, paint(f.sansBold, 22f, NewspaperCopy.INK))
            c.drawText("${NewspaperCopy.signed(t.change)}  ${NewspaperCopy.pct(t.pct)}", 250f, 142f, dim)
        } else {
            c.drawText("台股收盤暫時讀不到", 64f, 142f, dim)
        }

        val title = paint(f.blackletter, 92f, NewspaperCopy.INK).apply { textAlign = Paint.Align.CENTER }
        c.drawText("Splinklez", 800f, 118f, title)
        val seal = RectF(868f, 48f, 928f, 108f)
        fill(c, seal, NewspaperCopy.INK)
        val bao = paint(f.serifBold, 40f, NewspaperCopy.PAPER).apply { textAlign = Paint.Align.CENTER }
        c.drawText("報", 898f, 92f, bao)
        val sub = paint(f.serif, 28f, NewspaperCopy.INK).apply { textAlign = Paint.Align.CENTER }
        c.drawText("每 日 報", 800f, 158f, sub)

        val badge = RectF(1328f, 40f, 1552f, 168f)
        fill(c, badge, NewspaperCopy.INK)
        val a1 = paint(f.sansBold, 64f, NewspaperCopy.PAPER).apply { textAlign = Paint.Align.CENTER }
        c.drawText("A1", 1440f, 108f, a1)
        val yw = paint(f.sans, 26f, NewspaperCopy.PAPER).apply { textAlign = Paint.Align.CENTER }
        c.drawText("要聞", 1440f, 148f, yw)

        rule(c, 48f, 184f, 1552f, 3f)
        val date = paint(f.sans, 22f, NewspaperCopy.INK)
        c.drawText(NewspaperCopy.dateLine(at), 48f, 216f, date)
        val clock = paint(f.sans, 22f, NewspaperCopy.INK2).apply { textAlign = Paint.Align.RIGHT }
        c.drawText("${NewspaperCopy.clock(at)} 出刊", 1552f, 216f, clock)
        rule(c, 48f, 230f, 1552f, 2f)
        return 248f
    }

    private fun sections(c: Canvas, f: Fonts, issue: NewspaperIssue, top: Float): Float {
        val left = 48f
        val midRight = 1128f
        val sideL = 1152f
        val sideR = 1552f
        var y = top

        kicker(c, f, "頭版頭條", left, y)
        y += 28f
        val lead = issue.lead
        val head = paint(f.serifBold, 52f, NewspaperCopy.INK)
        y = wrap(c, lead?.title ?: "今日新聞暫時讀不到", left, y, midRight - left - 56f, head, 60f, 3)
        val meta = paint(f.sans, 20f, NewspaperCopy.INK3)
        val src = listOfNotNull(lead?.source?.takeIf { it.isNotBlank() }?.let { "【$it】" }, lead?.stamp).joinToString("  ")
        if (src.isNotBlank()) {
            c.drawText(src, left, y + 8f, meta)
            y += 32f
        }
        rule(c, left, y, midRight, 1.5f)
        y += 18f
        val bodyTop = y
        val bodyPaint = paint(f.serif, 26f, NewspaperCopy.INK2)
        val body = lead?.body?.ifBlank { lead.summary }.orEmpty().ifBlank { "新聞來源暫時沒有內文，稍後重新產生即可。" }
        y = wrap(c, body, left, y, midRight - left - 56f, bodyPaint, 36f, 8)
        vertical(c, f, NewspaperCopy.clip(lead?.summary ?: "中央社", 18), midRight - 28f, bodyTop, y)

        y += 18f
        kicker(c, f, "相關新聞", left, y)
        y += 26f
        val rel = issue.related
        y = wrap(c, rel?.title ?: "—", left, y, midRight - left, paint(f.serifBold, 32f, NewspaperCopy.INK), 40f, 2)
        y = wrap(c, rel?.summary.orEmpty(), left, y, midRight - left, paint(f.serif, 24f, NewspaperCopy.INK2), 32f, 3)
        if (!rel?.stamp.isNullOrBlank()) c.drawText("【${rel!!.category}】 ${rel.stamp}", left, y + 4f, meta)
        y += 28f

        kicker(c, f, "焦點延伸", left, y)
        y += 26f
        val ext = issue.extend
        val extRight = midRight - 168f
        y = wrap(c, ext?.title ?: "—", left, y, extRight - left, paint(f.serifBold, 30f, NewspaperCopy.INK), 38f, 2)
        val extBodyBottom = wrap(c, ext?.summary.orEmpty(), left, y, extRight - left, paint(f.serif, 22f, NewspaperCopy.INK2), 30f, 3)
        qr(c, f, NewspaperCopy.leadUrl(lead?.id), midRight - 150f, y - 8f, 140f, "掃描看頭條")
        y = max(extBodyBottom, y + 168f)

        // Right rail: 今日快訊
        var sy = top
        kicker(c, f, "今日快訊", sideL, sy)
        sy += 30f
        rule(c, sideL, sy, sideR, 1.5f)
        sy += 16f
        val flashes = issue.flashes.ifEmpty { listOfNotNull(issue.related, issue.extend) }
        flashes.take(5).forEach { s ->
            sy = wrap(c, "■ ${s.title}", sideL, sy, sideR - sideL, paint(f.serifBold, 24f, NewspaperCopy.INK), 32f, 3)
            sy = wrap(c, s.summary, sideL, sy, sideR - sideL, paint(f.sans, 20f, NewspaperCopy.INK3), 26f, 2)
            if (s.stamp.isNotBlank()) {
                c.drawText("【${s.category}】 ${s.stamp}", sideL, sy + 2f, paint(f.sans, 18f, NewspaperCopy.INK3))
                sy += 24f
            }
            sy += 10f
            rule(c, sideL, sy, sideR, 1f)
            sy += 14f
        }

        y = max(y, sy) + 8f
        rule(c, 48f, y, 1552f, 2f)
        y += 18f
        kicker(c, f, "焦點要聞", 48f, y)
        y += 28f
        val cols = issue.focus.ifEmpty { listOfNotNull(issue.lead) }
        val colW = 480f
        cols.take(3).forEachIndexed { i, s ->
            val x = 48f + i * (colW + 22f)
            var cy = y
            cy = wrap(c, s.title, x, cy, colW, paint(f.serifBold, 26f, NewspaperCopy.INK), 34f, 3)
            cy = wrap(c, s.summary, x, cy, colW, paint(f.serif, 20f, NewspaperCopy.INK2), 28f, 3)
            c.drawText("【${s.category}】 ${s.stamp}", x, cy + 4f, paint(f.sans, 18f, NewspaperCopy.INK3))
        }
        y += 168f
        rule(c, 48f, y, 1552f, 1.5f)
        y += 16f
        kicker(c, f, "新聞短波", 48f, y)
        y += 26f
        val shorts = issue.shorts
        val half = (shorts.size + 1) / 2
        shorts.take(6).forEachIndexed { i, s ->
            val col = if (i < half) 0 else 1
            val row = if (i < half) i else i - half
            val x = 48f + col * 760f
            val yy = y + row * 36f
            c.drawText("◆  ${NewspaperCopy.clip(s.title, 28)}", x, yy + 22f, paint(f.serif, 22f, NewspaperCopy.INK))
        }
        y += max(2, half) * 36f + 12f
        rule(c, 48f, y, 1552f, 2f)
        return y + 16f
    }

    private fun financeWeather(c: Canvas, f: Fonts, issue: NewspaperIssue, top: Float) {
        val y0 = top
        kicker(c, f, "台股・財經", 48f, y0)
        kicker(c, f, "全台氣象", 860f, y0)
        var y = y0 + 28f
        val m = issue.market
        val taiex = m?.taiex
        c.drawText("發行量加權", 48f, y + 28f, paint(f.sans, 20f, NewspaperCopy.INK2))
        if (taiex != null) {
            c.drawText(NewspaperCopy.num(taiex.close), 48f, y + 78f, paint(f.sansBold, 48f, NewspaperCopy.INK))
            c.drawText("${NewspaperCopy.signed(taiex.change)}   ${NewspaperCopy.pct(taiex.pct)}", 48f, y + 112f, paint(f.sans, 22f, NewspaperCopy.INK))
        } else {
            c.drawText("收盤資料暫時讀不到", 48f, y + 70f, paint(f.sans, 22f, NewspaperCopy.INK3))
        }
        c.drawText("資料：證交所收盤，漲紅跌綠。", 48f, y + 140f, paint(f.sans, 16f, NewspaperCopy.INK3))

        val headers = listOf("指數" to 280f, "收盤" to 430f, "漲跌" to 530f, "漲跌幅" to 640f)
        var hy = y
        headers.forEach { (t, x) -> c.drawText(t, x, hy + 18f, paint(f.sans, 16f, NewspaperCopy.INK3)) }
        hy += 28f
        (m?.indices ?: emptyList()).take(8).forEach { r ->
            val name = if (r.name == "發行量加權股價指數") "加權指數" else r.name.replace("指數", "")
            c.drawText(NewspaperCopy.clip(name, 8), 280f, hy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
            c.drawText(NewspaperCopy.num(r.close), 430f, hy + 18f, paint(f.mono, 18f, NewspaperCopy.INK))
            c.drawText(NewspaperCopy.signed(r.change), 530f, hy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
            c.drawText("${NewspaperCopy.arrow(r.change)}${NewspaperCopy.pct(r.pct)}", 640f, hy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
            hy += 26f
        }
        (m?.stocks ?: emptyList()).take(4).forEach { s ->
            c.drawText("${s.code} ${s.name}", 280f, hy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
            c.drawText(NewspaperCopy.num(s.close, if (s.close >= 100) 0 else 2), 430f, hy + 18f, paint(f.mono, 18f, NewspaperCopy.INK))
            c.drawText(NewspaperCopy.signed(s.change), 530f, hy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
            c.drawText("${NewspaperCopy.arrow(s.change)}${NewspaperCopy.pct(s.pct)}", 640f, hy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
            hy += 26f
        }

        var wy = y
        listOf("縣市" to 860f, "天氣" to 980f, "氣溫" to 1180f, "降雨" to 1360f).forEach { (t, x) ->
            c.drawText(t, x, wy + 18f, paint(f.sans, 16f, NewspaperCopy.INK3))
        }
        wy += 28f
        if (issue.cities.isEmpty()) {
            c.drawText(issue.weatherNote ?: "氣象資料暫時讀不到", 860f, wy + 24f, paint(f.sans, 20f, NewspaperCopy.INK3))
        } else {
            issue.cities.take(10).forEach { w ->
                c.drawText(NewspaperCopy.shortCity(w.city), 860f, wy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
                c.drawText(NewspaperCopy.clip(w.wx, 8), 980f, wy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
                val temp = if (w.minT != null && w.maxT != null) "${w.minT}–${w.maxT}℃" else "—"
                c.drawText(temp, 1180f, wy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
                c.drawText(w.pop?.let { "$it%" } ?: "—", 1360f, wy + 18f, paint(f.sans, 18f, NewspaperCopy.INK))
                wy += 26f
            }
        }
        c.drawText("資料：中央氣象署 36 小時天氣預報。", 860f, min(NewspaperCopy.HEIGHT - 90f, max(hy, wy) + 18f), paint(f.sans, 16f, NewspaperCopy.INK3))
    }

    private fun footer(c: Canvas, f: Fonts, issue: NewspaperIssue) {
        val y = NewspaperCopy.HEIGHT - 64f
        rule(c, 48f, y - 18f, 1552f, 1.5f)
        c.drawText("Splinklez 每日報 · 來源：Taiwan INFO (twinfo.huhm.cc)，非本報採訪", 48f, y + 10f, paint(f.sans, 18f, NewspaperCopy.INK2))
        val roc = NewspaperCopy.rocDate()
        c.drawText("$roc    AI 要聞版", 980f, y + 10f, paint(f.sans, 18f, NewspaperCopy.INK2))
        qr(c, f, NewspaperCopy.siteUrl(), 1456f, y - 8f, 88f, "掃描看新聞")
    }

    private fun qr(c: Canvas, f: Fonts, url: String, x: Float, y: Float, box: Float, caption: String) {
        val bits = runCatching { NewspaperQr.encode(url) }.getOrNull() ?: return
        val quiet = 8f
        val bg = RectF(x, y, x + box, y + box)
        fill(c, bg, NewspaperCopy.QR_BG)
        val inner = box - quiet * 2
        val cell = inner / bits.size
        val p = Paint().apply { color = NewspaperCopy.INK; isAntiAlias = false; style = Paint.Style.FILL }
        for (yy in 0 until bits.size) for (xx in 0 until bits.size) {
            if (!bits.at(xx, yy)) continue
            val l = x + quiet + xx * cell
            val t = y + quiet + yy * cell
            c.drawRect(l, t, l + cell, t + cell, p)
        }
        val cap = paint(f.sans, 16f, NewspaperCopy.INK).apply { textAlign = Paint.Align.CENTER }
        c.drawText(caption, x + box / 2f, y + box + 18f, cap)
    }

    private fun kicker(c: Canvas, f: Fonts, label: String, x: Float, y: Float) {
        val p = paint(f.sansBold, 20f, NewspaperCopy.PAPER)
        val w = p.measureText(label) + 20f
        fill(c, RectF(x, y, x + w, y + 28f), NewspaperCopy.INK)
        c.drawText(label, x + 10f, y + 21f, p)
    }

    private fun wrap(c: Canvas, text: String, x: Float, y: Float, width: Float, paint: Paint, lineH: Float, maxLines: Int): Float {
        if (text.isBlank()) return y
        var rest = text.trim()
        var yy = y
        var lines = 0
        while (rest.isNotEmpty() && lines < maxLines) {
            val count = paint.breakText(rest, true, width, null).coerceAtLeast(1)
            val last = lines == maxLines - 1 && count < rest.length
            val chunk = if (last) NewspaperCopy.clip(rest, count) else rest.take(count)
            yy += lineH
            c.drawText(chunk, x, yy, paint)
            rest = rest.drop(count).trimStart()
            lines++
        }
        return yy + 6f
    }

    private fun vertical(c: Canvas, f: Fonts, text: String, x: Float, top: Float, bottom: Float) {
        val p = paint(f.serif, 20f, NewspaperCopy.INK3).apply { textAlign = Paint.Align.CENTER }
        var y = top + 22f
        for (ch in text) {
            if (y > bottom) break
            c.drawText(ch.toString(), x, y, p)
            y += 24f
        }
    }

    private fun paint(tf: Typeface, size: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = tf
        textSize = size
        this.color = color
    }

    private fun rule(c: Canvas, x1: Float, y: Float, x2: Float, w: Float) {
        val p = Paint().apply { color = NewspaperCopy.INK; strokeWidth = w }
        c.drawLine(x1, y, x2, y, p)
    }

    private fun stroke(c: Canvas, r: RectF, w: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NewspaperCopy.INK; style = Paint.Style.STROKE; strokeWidth = w }
        c.drawRect(r, p)
    }

    private fun fill(c: Canvas, r: RectF, color: Int) {
        val p = Paint().apply { this.color = color; style = Paint.Style.FILL }
        c.drawRect(r, p)
    }
}
