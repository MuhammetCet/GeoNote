package com.example.geonote.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileDetailsTest {

    @Test
    fun valid_isTrimmedAndAtStripped() {
        val r = ProfileDetails.create(" Kahve ve eski sokaklar ", " İstanbul ", listOf("Tarih", "Yemek"), "@ayse.gezer")
        assertEquals(ProfileDetails("Kahve ve eski sokaklar", "İstanbul", listOf("Tarih", "Yemek"), "ayse.gezer"), r.getOrNull())
    }

    @Test
    fun allEmpty_isValid() {
        assertEquals(ProfileDetails("", "", emptyList(), ""), ProfileDetails.create("", "", emptyList(), "").getOrNull())
    }

    @Test
    fun tooLongBio_isRejected() {
        assertEquals("Hakkımda en fazla 160 karakter olabilir.",
            ProfileDetails.create("a".repeat(161), "", emptyList(), "").exceptionOrNull()?.message)
    }

    @Test
    fun tooLongCity_isRejected() {
        assertEquals("Şehir en fazla 40 karakter olabilir.",
            ProfileDetails.create("", "x".repeat(41), emptyList(), "").exceptionOrNull()?.message)
    }

    @Test
    fun tooManyOrUnknownInterests_areRejected() {
        val six = ProfileDetails.INTERESTS.take(6)
        assertEquals("En fazla 5 ilgi alanı seçebilirsin.",
            ProfileDetails.create("", "", six, "").exceptionOrNull()?.message)
        assertNull(ProfileDetails.create("", "", listOf("Uzay"), "").getOrNull())
    }

    @Test
    fun badInstagram_isRejected() {
        assertEquals("Instagram kullanıcı adı yalnızca harf, rakam, nokta ve alt çizgi içerebilir.",
            ProfileDetails.create("", "", emptyList(), "ayşe gezer").exceptionOrNull()?.message)
    }
}
