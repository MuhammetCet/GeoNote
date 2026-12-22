package com.example.geonote.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceSearchCacheTest {
    private var now = 0L
    private fun cache(max: Int = 2, ttl: Long = 1000) = TimedLruCache<String, Int>(max, ttl) { now }

    @Test
    fun hit_returnsStoredValue() {
        val c = cache()
        c.put("a", 1)
        assertEquals(1, c.get("a"))
    }

    @Test
    fun expired_returnsNullAndRemoves() {
        val c = cache()
        c.put("a", 1)
        now = 1000
        assertNull(c.get("a"))
        assertEquals(0, c.size)
    }

    @Test
    fun eviction_dropsLeastRecentlyUsed() {
        val c = cache(max = 2)
        c.put("a", 1)
        c.put("b", 2)
        c.get("a")
        c.put("c", 3)
        assertNull(c.get("b"))
        assertEquals(1, c.get("a"))
        assertEquals(3, c.get("c"))
    }

    @Test
    fun normalizeQuery_trimsLowercasesTurkishAndCollapsesSpaces() {
        assertEquals("ıstanbul kadıköy", normalizeQuery("  ISTANBUL   Kadıköy "))
        assertEquals("istanbul", normalizeQuery("İSTANBUL"))
    }

    @Test
    fun coordKey_roundsToFourDecimals() {
        assertEquals(coordKey(39.92501, 32.83694), coordKey(39.92504, 32.83691))
        assertEquals("39.9250,32.8369", coordKey(39.92501, 32.83694))
    }

    @Test
    fun turkishVariants_anitkabir() {
        val v = turkishVariants("anitkabir")
        assertEquals("anıtkabir", v.first())
        assertTrue(v.size <= 2)
    }

    @Test
    fun turkishVariants_emptyWhenHasTurkishLetters() {
        assertTrue(turkishVariants("anıtkabir").isEmpty())
        assertTrue(turkishVariants("Göreme").isEmpty())
    }

    @Test
    fun turkishVariants_noChangeableLetters_isEmpty() {
        assertTrue(turkishVariants("ab").isEmpty())
    }
}
