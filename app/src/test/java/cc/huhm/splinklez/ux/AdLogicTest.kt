package cc.huhm.splinklez.ux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdLogicTest {
    @Test
    fun adsGoAfterTheThirdItemThenEveryEight() {
        assertNull(AdLogic.slotAfter(0))
        assertNull(AdLogic.slotAfter(1))
        assertEquals(0, AdLogic.slotAfter(2))
        assertNull(AdLogic.slotAfter(3))
        assertNull(AdLogic.slotAfter(9))
        assertEquals(1, AdLogic.slotAfter(10))
        assertEquals(2, AdLogic.slotAfter(18))
    }

    @Test
    fun safetyStoriesNeverGetAnAd() {
        assertTrue(AdLogic.isSafetyTopic("花蓮外海發生規模 6 地震"))
        assertTrue(AdLogic.isSafetyTopic("海嘯警報解除"))
        assertFalse(AdLogic.isSafetyTopic("工會證書核發爭議"))
        assertFalse(AdLogic.isSafetyTopic("中小學運動會登場"))
    }
}
