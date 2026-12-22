package com.example.geonote.data.model

// users/{uid}/social/links belgesi. "" = yok. Sınırlar Firestore kurallarıyla aynıdır.
data class SocialLinks(
    val instagram: String = "",
    val x: String = "",
    val tiktok: String = "",
    val facebook: String = ""
) {
    val isEmpty: Boolean get() = instagram.isEmpty() && x.isEmpty() && tiktok.isEmpty() && facebook.isEmpty()

    companion object {
        private val INSTAGRAM = Regex("^[A-Za-z0-9._]{0,30}$")
        private val X = Regex("^[A-Za-z0-9_]{0,15}$")
        private val TIKTOK = Regex("^[A-Za-z0-9._]{0,30}$")
        private val FACEBOOK = Regex("^[A-Za-z0-9.]{0,50}$")

        // Yapıştırılmış profil adresini ve baştaki @ işaretini temizler
        private fun clean(raw: String, vararg hosts: String): String {
            var s = raw.trim()
            s = s.replace(Regex("^(https?://)?(www\\.|m\\.|mobile\\.)?", RegexOption.IGNORE_CASE), "")
            for (h in hosts) {
                if (s.startsWith(h, ignoreCase = true)) {
                    s = s.substring(h.length)
                    break
                }
            }
            s = s.substringBefore('?').substringBefore('#').trimEnd('/').substringBefore('/')
            return s.removePrefix("@").trim()
        }

        fun create(instagram: String, x: String, tiktok: String, facebook: String): Result<SocialLinks> {
            val ig = clean(instagram, "instagram.com/")
            val xx = clean(x, "x.com/", "twitter.com/")
            val tt = clean(tiktok, "tiktok.com/")
            val fb = clean(facebook, "facebook.com/", "fb.com/")
            return when {
                !ig.matches(INSTAGRAM) -> fail("Instagram kullanıcı adı en fazla 30 karakter olabilir ve yalnızca harf, rakam, nokta ve _ içerebilir.")
                !xx.matches(X) -> fail("X kullanıcı adı en fazla 15 karakter olabilir ve yalnızca harf, rakam ve _ içerebilir.")
                !tt.matches(TIKTOK) -> fail("TikTok kullanıcı adı en fazla 30 karakter olabilir ve yalnızca harf, rakam, nokta ve _ içerebilir.")
                !fb.matches(FACEBOOK) -> fail("Facebook kullanıcı adı en fazla 50 karakter olabilir ve yalnızca harf, rakam ve nokta içerebilir.")
                else -> Result.success(SocialLinks(ig, xx, tt, fb))
            }
        }

        private fun fail(message: String) = Result.failure<SocialLinks>(IllegalArgumentException(message))
    }
}
