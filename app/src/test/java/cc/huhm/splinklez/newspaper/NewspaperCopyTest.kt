package cc.huhm.splinklez.newspaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class NewspaperCopyTest {
    private val noon = ZonedDateTime.of(2026, 12, 22, 20, 30, 0, 0, ZoneId.of("Asia/Taipei"))

    @Test
    fun fileNameUsesIsoDate() {
        assertEquals("splinklez-newspaper-2026-12-22.png", NewspaperCopy.fileName(noon))
    }

    @Test
    fun dateLineMatchesBroadsheet() {
        val line = NewspaperCopy.dateLine(noon)
        assertTrue(line.contains("中華民國115年12月22日 星期二"))
        assertTrue(line.contains("2026/12/22"))
        assertTrue(line.contains("台北發行"))
        assertTrue(line.contains("每日免費發行"))
        assertEquals(41L, NewspaperCopy.edition(noon))
    }

    @Test
    fun leadUrlFallsBackToHome() {
        assertEquals("https://splinklez.huhm.cc/news/20261219-cee37dc7", NewspaperCopy.leadUrl("20261219-cee37dc7"))
        assertEquals("https://splinklez.huhm.cc/", NewspaperCopy.leadUrl(null))
        assertEquals("https://splinklez.huhm.cc/", NewspaperCopy.leadUrl("  "))
        assertEquals("https://splinklez.huhm.cc/", NewspaperCopy.siteUrl())
    }

    @Test
    fun arrowsStayMonochromeGlyphs() {
        assertEquals("▲", NewspaperCopy.arrow(1.2))
        assertEquals("▼", NewspaperCopy.arrow(-0.3))
        assertEquals("—", NewspaperCopy.arrow(0.0))
        assertEquals("▲ 1,083.31", NewspaperCopy.signed(1083.31))
    }

    @Test
    fun paperIsWarmGrayAndInkIsCharcoal() {
        assertEquals(0xFFE7E3D7.toInt(), NewspaperCopy.PAPER)
        assertEquals(0xFF171717.toInt(), NewspaperCopy.INK)
        assertEquals(0xFFF0EDE3.toInt(), NewspaperCopy.QR_BG)
        assertEquals(1600, NewspaperCopy.WIDTH)
        assertEquals(2133, NewspaperCopy.HEIGHT)
    }

    @Test
    fun qrEncodesLeadAndHomeUrls() {
        val lead = NewspaperQr.encode(NewspaperCopy.leadUrl("20261219-cee37dc7"))
        val home = NewspaperQr.encode(NewspaperCopy.siteUrl())
        assertTrue(lead.size >= 21)
        assertTrue(home.size >= 21)
        assertTrue(lead.dark.any { it })
        assertTrue(lead.dark.any { !it })
        assertTrue(home.dark.any { it })
        assertTrue(home.dark.any { !it })
    }
}
