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
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Replacement for the recovered WeatherDetailScreen Trend: temperature labels sit above the points,
 * hour labels sit on their own row, ticks are spaced so they don't run together, and the last label
 * is not clipped.
 *
 * Hooked in from recovery/patcher/VersionPatch.java (replaces Trend(Detail, Composer, I)).
 */
@Composable
fun SpzTrend(d: Detail) {
    val hours = d.hourly.filter { it.temp != null }.take(25)
    if (hours.size < 2) {
        Text("目前沒有未來 24 小時的溫度資料。", style = Type.serifBody, modifier = Modifier.padding(vertical = 8.dp))
        return
    }
    val ink = Ink.Ink.toArgb()
    val dim = Ink.Ink3.toArgb()
    val lacquer = Ink.Lacquer
    val slots = d.slots
    Canvas(Modifier.fillMaxWidth().height(200.dp).padding(top = 4.dp, bottom = 2.dp)) {
        val padX = 28f * density
        val top = 28f * density
        val bottom = 44f * density
        val temps = hours.map { it.temp!! }
        val lo = (temps.minOrNull() ?: 0.0) - 1
        val hi = (temps.maxOrNull() ?: 1.0) + 1
        val spanY = (hi - lo).let { if (it == 0.0) 1.0 else it }
        fun xAt(i: Int) = padX + i * (size.width - padX * 2) / (hours.size - 1)
        fun yAt(t: Double) = top + ((hi - t) * (size.height - top - bottom) / spanY).toFloat()
        val t0 = parseTime(hours.first().t)
        val t1 = parseTime(hours.last().t)
        val span = (t1 - t0).let { if (it <= 0) 1L else it }
        // 3-hour PoP bars under the line, in the reserved bottom band.
        val barBand = 28f * density
        for (s in slots) {
            val a = ((parseTime(s.start) - t0).toFloat() / span).coerceIn(-0.1f, 1.1f)
            val b = ((parseTime(s.end) - t0).toFloat() / span).coerceIn(-0.1f, 1.1f)
            if (b <= 0f || a >= 1f) continue
            val xa = padX + a.coerceIn(0f, 1f) * (size.width - padX * 2)
            val xb = padX + b.coerceIn(0f, 1f) * (size.width - padX * 2)
            val pop = (s.pop ?: 0).coerceIn(0, 100)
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
            val y = yAt(h.temp!!)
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
            // Don't draw the last tick if it would sit on top of the previous one.
            if (last && i % step != 0 && xAt(i) - xAt(i - (i % step)) < 36f * density) return@forEachIndexed
            val x = xAt(i)
            val y = yAt(h.temp!!)
            drawCircle(color = Ink.Ink, radius = 2.6f * density, center = Offset(x, y))
            nc.drawText("${h.temp!!.toInt()}°", x, y - 10f * density, tempPaint)
            nc.drawText(hourLabel(h.t), x, size.height - 6f * density, hourPaint)
        }
    }
}

private val TAIPEI = ZoneId.of("Asia/Taipei")
private val HH = DateTimeFormatter.ofPattern("H時").withZone(TAIPEI)

private fun parseTime(s: String): Long =
    runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrElse {
        runCatching { java.time.LocalDateTime.parse(s.replace(" ", "T")).atZone(TAIPEI).toInstant().toEpochMilli() }.getOrDefault(0L)
    }

private fun hourLabel(s: String): String =
    runCatching { HH.format(java.time.Instant.ofEpochMilli(parseTime(s))) }.getOrDefault("")
