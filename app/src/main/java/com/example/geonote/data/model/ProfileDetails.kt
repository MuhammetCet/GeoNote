package com.example.geonote.data.model

import com.example.geonote.data.moderation.ContentFilter
import com.example.geonote.data.moderation.Verdict

// Kullanıcının kendi düzenleyebildiği profil bilgileri (görünen ad ve katılma tarihi değişmez).
// Sınırlar Firestore güvenlik kurallarıyla aynıdır; ikisi de uyumlu kalmalı.
data class ProfileDetails(
    val bio: String,
    val city: String,
    val interests: List<String>,
    val instagram: String
) {
    companion object {
        const val MAX_BIO = 160
        const val MAX_CITY = 40
        const val MAX_INTERESTS = 5
        val INTERESTS = listOf("Doğa", "Tarih", "Yemek", "Deniz", "Kamp", "Şehir", "Müze", "Fotoğraf")
        private val INSTAGRAM = Regex("^[A-Za-z0-9._]{0,30}$")

        // Girdiyi temizler (boşluk, baştaki @) ve kurallara uymuyorsa Türkçe hata döner
        fun create(bio: String, city: String, interests: List<String>, instagram: String): Result<ProfileDetails> {
            val b = bio.trim()
            val c = city.trim()
            val i = interests.distinct()
            val ig = instagram.trim().removePrefix("@")
            return when {
                b.length > MAX_BIO -> fail("Hakkımda en fazla $MAX_BIO karakter olabilir.")
                c.length > MAX_CITY -> fail("Şehir en fazla $MAX_CITY karakter olabilir.")
                ContentFilter.check(b, c) != Verdict.CLEAN -> fail("Hakkımda ya da şehir uygunsuz olabilecek bir ifade içeriyor. Değiştirip tekrar dene.")
                i.size > MAX_INTERESTS -> fail("En fazla $MAX_INTERESTS ilgi alanı seçebilirsin.")
                i.any { it !in INTERESTS } -> fail("Geçersiz ilgi alanı.")
                !ig.matches(INSTAGRAM) -> fail("Instagram kullanıcı adı yalnızca harf, rakam, nokta ve alt çizgi içerebilir.")
                else -> Result.success(ProfileDetails(b, c, i, ig))
            }
        }

        private fun fail(message: String) = Result.failure<ProfileDetails>(IllegalArgumentException(message))
    }
}
