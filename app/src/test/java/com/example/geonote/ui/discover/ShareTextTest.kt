package com.example.geonote.ui.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareTextTest {
    @Test
    fun text_withPlace() {
        assertEquals("\"Galata\" — Beyoğlu, İstanbul\nGeoNote'ta paylaşıldı", shareText("Galata", "Beyoğlu, İstanbul"))
    }

    @Test
    fun text_withoutPlace_orTitle() {
        assertEquals("\"Galata\"\nGeoNote'ta paylaşıldı", shareText(" Galata ", null))
        assertEquals("\"Bir anı\"\nGeoNote'ta paylaşıldı", shareText("", " "))
    }

    @Test
    fun snippet_isLimited() {
        assertEquals("kısa metin", shareSnippet("  kısa\nmetin "))
        val long = shareSnippet("a".repeat(500))
        assertEquals(141, long.length)
        assertTrue(long.endsWith("…"))
    }
}
