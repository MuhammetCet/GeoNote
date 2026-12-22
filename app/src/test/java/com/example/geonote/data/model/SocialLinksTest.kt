package com.example.geonote.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialLinksTest {
    @Test
    fun trimsAndStripsAt() {
        val l = SocialLinks.create(" @ayse ", "@ayse_x", "@tt.user", " fb.user ").getOrThrow()
        assertEquals(SocialLinks("ayse", "ayse_x", "tt.user", "fb.user"), l)
    }

    @Test
    fun stripsPastedUrls() {
        val l = SocialLinks.create(
            "https://www.instagram.com/ayse.gezgin/?hl=tr",
            "https://twitter.com/ayse",
            "tiktok.com/@ayse.tt",
            "https://facebook.com/ayse.f/"
        ).getOrThrow()
        assertEquals(SocialLinks("ayse.gezgin", "ayse", "ayse.tt", "ayse.f"), l)
        assertEquals("a", SocialLinks.create("", "x.com/a", "", "").getOrThrow().x)
    }

    @Test
    fun emptyIsValid() {
        assertTrue(SocialLinks.create("", "", "", "").getOrThrow().isEmpty)
    }

    @Test
    fun xTooLong_hasTurkishMessage() {
        val e = SocialLinks.create("", "a".repeat(16), "", "").exceptionOrNull()
        assertEquals("X kullanıcı adı en fazla 15 karakter olabilir ve yalnızca harf, rakam ve _ içerebilir.", e?.message)
    }

    @Test
    fun invalidChars_namePlatform() {
        assertTrue(SocialLinks.create("a b", "", "", "").exceptionOrNull()!!.message!!.startsWith("Instagram"))
        assertTrue(SocialLinks.create("", "a.b", "", "").exceptionOrNull()!!.message!!.startsWith("X "))
        assertTrue(SocialLinks.create("", "", "a-b", "").exceptionOrNull()!!.message!!.startsWith("TikTok"))
        assertTrue(SocialLinks.create("", "", "", "a_b").exceptionOrNull()!!.message!!.startsWith("Facebook"))
    }

    @Test
    fun lengthLimits() {
        assertTrue(SocialLinks.create("a".repeat(31), "", "", "").isFailure)
        assertTrue(SocialLinks.create("a".repeat(30), "", "a".repeat(30), "a".repeat(50)).isSuccess)
        assertTrue(SocialLinks.create("", "", "", "a".repeat(51)).isFailure)
    }
}
