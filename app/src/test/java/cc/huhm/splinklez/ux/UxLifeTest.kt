package cc.huhm.splinklez.ux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UxLifeTest {
    @Test
    fun parseOrderDropsUnknownAndFillsMissing() {
        val order = UxLife.parseOrder(listOf("news", "bogus", "weather", "news"))
        assertEquals("news", order[0])
        assertEquals("weather", order[1])
        assertTrue(order.contains("oil"))
        assertEquals(UxLife.HOME_IDS.size, order.size)
        assertEquals(order.toSet().size, order.size)
    }

    @Test
    fun parseWatchlistKeepsUniqueCodes() {
        assertEquals(listOf("2330", "2454", "1101"), UxLife.parseWatchlist(listOf("2330", "2330", "2454", "xyz", "1101")))
        val many = (0 until 25).map { (1000 + it).toString() }
        assertEquals(20, UxLife.parseWatchlist(many).size)
    }
}
