package cc.huhm.splinklez.polish

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolishTextTest {
    @Test
    fun uniqueKeepsFirstOfEachName() {
        val rows = PolishText.uniqueBy(
            listOf("發行量加權股價指數", "臺灣50指數", "發行量加權股價指數", ""),
        ) { it }
        assertEquals(listOf("發行量加權股價指數", "臺灣50指數"), rows)
    }

    @Test
    fun fmtNumUsesTwoDecimals() {
        assertEquals("23456.10", PolishText.fmtNum(23456.1))
        assertEquals("-12.00", PolishText.fmtNum(-12.0))
        assertEquals("–", PolishText.fmtNum(Double.NaN))
    }

    @Test
    fun lastUpdatedIsTaipeiClock() {
        assertEquals("最後更新 04:05", PolishText.lastUpdated("2026-11-29T04:05:00+08:00"))
        assertEquals(null, PolishText.lastUpdated(""))
        assertEquals("最後更新 18:05", PolishText.lastUpdatedClock("18:05"))
    }

    @Test
    fun pinMovesToFrontAndRestoresDefault() {
        val order = listOf("weather", "market", "news", "oil")
        val pinned = PolishText.pinFirst(order, "oil")
        assertEquals(listOf("oil", "weather", "market", "news"), pinned)
        assertEquals(pinned, PolishText.pinFirst(pinned, "oil"))
        assertEquals(order, PolishText.unpinToDefault(pinned, "oil", order))
    }

    @Test
    fun pageSliceGrows() {
        val first = PolishText.pageSlice(listOf(1, 2, 3, 4, 5), 1, 2)
        assertEquals(listOf(1, 2), first.shown)
        assertTrue(first.hasMore)
        assertEquals(3, first.pages)
        val all = PolishText.pageSlice(listOf(1, 2, 3, 4, 5), 3, 2)
        assertEquals(listOf(1, 2, 3, 4, 5), all.shown)
        assertFalse(all.hasMore)
    }

    @Test
    fun plainErrorsAreActionable() {
        assertTrue(PolishText.plainToolError("ETIMEDOUT").contains("逾時"))
        assertTrue(PolishText.plainToolError("fetch failed").contains("網路"))
        assertTrue(PolishText.plainToolError("403 forbidden").contains("權限"))
        assertTrue(PolishText.plainToolError("").contains("忽略這步"))
        assertTrue(PolishText.plainToolError("x".repeat(200)).endsWith("…"))
    }

    @Test
    fun confirmCopyIsSpecific() {
        assertTrue(PolishText.Confirm.logout.contains("這支手機"))
        assertTrue(PolishText.Confirm.logoutAll.contains("所有裝置"))
        assertTrue(PolishText.Confirm.clearMemory.contains("不能復原"))
        assertTrue(PolishText.Confirm.exportData.contains("JSON"))
        assertEquals("收盤・非即時", PolishText.CLOSED_NOTE)
        assertTrue(PolishText.lastUpdatedClock(PolishText.clockNow()).startsWith("最後更新 "))
    }
}
