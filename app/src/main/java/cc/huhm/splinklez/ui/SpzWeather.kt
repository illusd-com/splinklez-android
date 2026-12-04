package cc.huhm.splinklez.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Replacement for the recovered WeatherDetailScreen Trend: temperature labels sit above the points,
 * hour labels sit on their own row, ticks are spaced so they don't run together, and the last label
 * is not clipped.
 *
 * Hooked in from recovery/patcher/VersionPatch.java (replaces Trend(Detail, Composer, I)).
 * `Detail` / `Hour` / `Slot` are file-private in the recovered WeatherDetailScreen, so this
 * function takes Any and reads them through the public getters (package-visible class, public methods).
 */
@Composable
fun SpzTrend(d: Any) {
    if (!cc.huhm.splinklez.HookGuard.on(cc.huhm.splinklez.HookGuard.TREND)) {
        Text("溫度趨勢圖暫停顯示。", style = Type.serifBody, modifier = Modifier.padding(vertical = 8.dp))
        return
    }
    val hours = runCatching { hoursOf(d) }.getOrDefault(emptyList())
    if (hours.size < 2) {
        Text("目前沒有未來 24 小時的溫度資料。", style = Type.serifBody, modifier = Modifier.padding(vertical = 8.dp))
        return
    }
    val ink = Ink.Ink.toArgb()
    val dim = Ink.Ink3.toArgb()
    val lacquer = Ink.Lacquer
    val slots = slotsOf(d)
    Canvas(Modifier.fillMaxWidth().height(220.dp).padding(top = 4.dp, bottom = 2.dp)) {
        val padX = 36f * density
        val top = 28f * density
        val bottom = 58f * density
        val temps = hours.map { it.temp }
        val lo = (temps.minOrNull() ?: 0.0) - 1
        val hi = (temps.maxOrNull() ?: 1.0) + 1
        val spanY = (hi - lo).let { if (it == 0.0) 1.0 else it }
        fun xAt(i: Int) = padX + i * (size.width - padX * 2) / (hours.size - 1)
        fun yAt(t: Double) = top + ((hi - t) * (size.height - top - bottom) / spanY).toFloat()
        val t0 = parseTime(hours.first().t)
        val t1 = parseTime(hours.last().t)
        val span = (t1 - t0).let { if (it <= 0) 1L else it }
        val barBand = 28f * density
        for (s in slots) {
            val a = ((parseTime(s.start) - t0).toFloat() / span).coerceIn(-0.1f, 1.1f)
            val b = ((parseTime(s.end) - t0).toFloat() / span).coerceIn(-0.1f, 1.1f)
            if (b <= 0f || a >= 1f) continue
            val xa = padX + a.coerceIn(0f, 1f) * (size.width - padX * 2)
            val xb = padX + b.coerceIn(0f, 1f) * (size.width - padX * 2)
            val pop = s.pop.coerceIn(0, 100)
            val h = (pop / 100f) * barBand
            drawRect(
                color = if (pop >= 60) lacquer else Ink.Hair,
                topLeft = Offset(xa + 2, size.height - bottom + 6 + (barBand - h)),
                size = Size((xb - xa - 4).coerceAtLeast(0f), h),
                alpha = 0.45f,
            )
        }
        val line = Path()
        hours.forEachIndexed { i, h ->
            val x = xAt(i)
            val y = yAt(h.temp)
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        val area = Path().apply {
            addPath(line)
            lineTo(xAt(hours.lastIndex), size.height - bottom)
            lineTo(xAt(0), size.height - bottom)
            close()
        }
        drawPath(area, color = lacquer, alpha = 0.08f)
        drawPath(line, color = lacquer, style = Stroke(width = 2.2f * density))

        val tempPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textAlign = Paint.Align.CENTER
            textSize = 11f * density
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val hourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dim
            textAlign = Paint.Align.CENTER
            textSize = 11f * density
        }
        val step = when {
            hours.size <= 8 -> 1
            hours.size <= 16 -> 3
            else -> 6
        }
        val nc = drawContext.canvas.nativeCanvas
        hours.forEachIndexed { i, h ->
            val last = i == hours.lastIndex
            if (i % step != 0 && !last) return@forEachIndexed
            if (last && i % step != 0 && xAt(i) - xAt(i - (i % step)) < 36f * density) return@forEachIndexed
            val x = xAt(i)
            val y = yAt(h.temp)
            drawCircle(color = Ink.Ink, radius = 2.6f * density, center = Offset(x, y))
            nc.drawText("${h.temp.toInt()}°", x, y - 10f * density, tempPaint)
            nc.drawText(hourLabel(h.t), x, size.height - 6f * density, hourPaint)
        }
    }
}

private data class HourPt(val t: String, val temp: Double)
private data class SlotPt(val start: String, val end: String, val pop: Int)

private fun call(obj: Any, name: String): Any? =
    runCatching { obj.javaClass.getMethod(name).invoke(obj) }.getOrNull()

private fun hoursOf(d: Any): List<HourPt> =
    ((call(d, "getHourly") as? List<*>) ?: emptyList<Any?>()).mapNotNull { h ->
        h ?: return@mapNotNull null
        val temp = call(h, "getTemp") as? Double ?: return@mapNotNull null
        val t = call(h, "getT") as? String ?: return@mapNotNull null
        HourPt(t, temp)
    }.take(25)

private fun slotsOf(d: Any): List<SlotPt> {
    val raw = (call(d, "getSlots") as? List<*>) ?: emptyList<Any?>()
    return raw.mapIndexedNotNull { i, s ->
        s ?: return@mapIndexedNotNull null
        val start = call(s, "getStart") as? String ?: return@mapIndexedNotNull null
        val pop = (call(s, "getPop") as? Int) ?: 0
        val next = raw.getOrNull(i + 1)?.let { call(it, "getStart") as? String }
        val end = next ?: Instant.ofEpochMilli(parseTime(start) + 3 * 3_600_000L).toString()
        SlotPt(start, end, pop)
    }
}

private val TAIPEI = ZoneId.of("Asia/Taipei")
private val HH = DateTimeFormatter.ofPattern("H時").withZone(TAIPEI)

private fun parseTime(s: String): Long =
    runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrElse {
        runCatching { java.time.LocalDateTime.parse(s.replace(" ", "T")).atZone(TAIPEI).toInstant().toEpochMilli() }.getOrDefault(0L)
    }

private fun hourLabel(s: String): String =
    runCatching { HH.format(Instant.ofEpochMilli(parseTime(s))) }.getOrDefault("")
