package cc.huhm.splinklez.life

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LifeCatalogTest {
    @Test
    fun twentyUniqueSlugs() {
        assertEquals(20, LifeCatalog.items.size)
        assertEquals(20, LifeCatalog.items.map { it.slug }.toSet().size)
        for (g in LifeCatalog.groups) {
            assertTrue(g, LifeCatalog.items.any { it.group == g })
        }
        assertEquals("雷達回波與衛星雲圖", LifeCatalog.get("radar")?.title)
        assertNull(LifeCatalog.get("nope"))
        assertTrue(LifeCatalog.get("pomodoro")!!.native)
        assertTrue(LifeCatalog.get("gobag")!!.needLogin)
        assertNotNull(LifeCatalog.get("invoice"))
    }
}

class InvoiceCoreTest {
    private val period = InvoicePeriod(
        title = "114年09-10月中獎號碼",
        special = "12345678",
        grand = "87654321",
        first = listOf("11112222"),
        sixth = listOf("999"),
    )

    @Test
    fun parsesQrAndPlainNumbers() {
        val qr = InvoiceCore.parse("AB1234567811409254321deadbeef")!!
        assertEquals("AB", qr.track)
        assertEquals("12345678", qr.number)
        assertEquals("1140925", qr.rocDate)
        assertEquals("87654321", InvoiceCore.parse("ab-87654321")!!.number)
        assertEquals("11112222", InvoiceCore.parse("請對獎 11112222")!!.number)
        assertNull(InvoiceCore.parse("hi"))
    }

    @Test
    fun matchesPrizesAndTails() {
        assertEquals("特別獎", InvoiceCore.match("12345678", period)?.level)
        assertEquals("頭獎", InvoiceCore.match("11112222", period)?.level)
        assertEquals(200, InvoiceCore.match("00000222", period)?.amount)
        assertEquals("增開六獎", InvoiceCore.match("88888999", period)?.level)
        assertNull(InvoiceCore.match("00000000", period))
    }
}
