package com.example.geonote.data.moderation

import com.example.geonote.data.model.NoteEntity
import com.example.geonote.data.model.NoteNetwork
import com.example.geonote.data.model.targetVisibility
import com.example.geonote.data.model.toEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ContentFilterTest {

    private fun expect(verdict: Verdict, vararg texts: String) =
        texts.forEach { assertEquals(it, verdict, ContentFilter.check(it)) }

    @Test
    fun clearProfanity_isBanned() = expect(
        Verdict.BANNED,
        "erenin gotunu sikim", "Siktir git", "SİKTİR", "SIKTIR", "orospu çocuğu", "Orospunun biri", "amk ya", "aq",
        "amına koyayım", "amina koyim", "piç", "piçler burada", "göt herif", "yarrak", "yarrağı", "ibneler", "pezevenk",
        "s1kt1r", "0rospu", "siktiiiiir", "ananı sikeyim", "fucking place", "satır\nsiktir\nsatır"
    )

    @Test
    fun ambiguousOrHidden_goesToReview() = expect(
        Verdict.SUSPICIOUS,
        "sik sik geldik", "Amina ile gezdik", "s.i.k.t.i.r", "a m k", "s*ktir", "o.ç", "sik-tir", "şerefsiz garson",
        "bok gibi yer", "aptal rehber", "casino gecesi", "geri zekalı", "gerizekalı"
    )

    @Test
    fun ordinaryTravelText_isClean() = expect(
        Verdict.CLEAN,
        "", "Klasik bir akşam", "Sık sık geldiğimiz yer", "Sıkıştık ama değdi", "Beni müzeye götürdü", "Götürü usulü",
        "Hindistan'ın Sikkim eyaleti", "Eski sikke müzesi", "Şikayetim yok", "Koç Müzesi", "Boks maçı", "Bokluca köyü",
        "Seksen yıllık çınar", "Amasya elması", "Hamam sefası", "Tamam mı", "M.K. Atatürk anıtı", "Amin", "Pickering",
        "Gotik katedral", "Esrarengiz mağara", "İbnülemin konağı", "4x4 ile 5'te çıktık", "3*5 metre", "Taşa oturduk",
        "Kumarlı köyü", "Çok güzeldi... Tekrar gelirim!", "Bakımlı, temiz, sakin", "Yaraka sahili", "Ankara", "A B C blok",
        "Şehrin en güzel manzarası", "Sikago değil Chicago", "Kahvaltı 10/10", "1. gün: Kapadokya, 2. gün: Ihlara"
    )

    @Test
    fun names_joinedProfanityIsSuspicious() {
        assertEquals(Verdict.BANNED, ContentFilter.checkName("orospu_cocugu"))
        assertEquals(Verdict.BANNED, ContentFilter.checkName("siktir.git"))
        assertEquals(Verdict.SUSPICIOUS, ContentFilter.checkName("xxorospuxx"))
        assertEquals(Verdict.BANNED, ContentFilter.checkName("0r0spucuk"))
        listOf("semra", "mamict", "Ayşe Yılmaz", "Koç_1907", "Işık Götürmez", "ali.123", "Amine", "Ekrem S.")
            .forEach { assertEquals(it, Verdict.CLEAN, ContentFilter.checkName(it)) }
    }

    // Uygulama ile sunucu kuralları aynı listeyi kullanmazsa anılar sessizce yüklenemez
    @Test
    fun rulesFile_usesTheSamePatterns() {
        val rules = listOf(File("../firestore.rules"), File("firestore.rules")).first { it.exists() }.readText()
        assertTrue(rules.contains("(" + ContentFilter.BANNED + ")"))
        assertTrue(rules.contains("(" + ContentFilter.SUSPICIOUS + ")"))
    }

    // Kuraldaki tam eşleşme deseninin reddettiği hiçbir metin uygulamada temiz görünmemeli
    @Test
    fun rulesRegex_neverStricterThanApp() {
        val shape = { p: String -> Regex("(?s)(.*[^a-zçğıöşü])?($p)([^a-zçğıöşü].*)?") }
        val banned = shape(ContentFilter.BANNED)
        val shady = shape(ContentFilter.SUSPICIOUS)
        assertTrue(banned.matches("x\nsiktir git"))
        listOf("âsiktir", "SIKI tuttuk", "SIKTI", "BOK", "5siktir", "sik", "PIC", "Işık", "sikkim").forEach {
            val low = it.lowercase(java.util.Locale.ROOT)
            if (banned.matches(low)) assertEquals(it, Verdict.BANNED, ContentFilter.check(it))
            else if (shady.matches(low)) assertTrue(it, ContentFilter.check(it) != Verdict.CLEAN)
        }
    }

    private fun note(title: String, public: Boolean = true, review: String = "") = NoteEntity(
        id = "1", title = title, description = "", latitude = 41.0, longitude = 29.0, isPublic = public, review = review)

    @Test
    fun targetVisibility_followsVerdictReviewAndName() {
        assertEquals("public", note("Galata").targetVisibility())
        assertEquals("pending", note("Galata").targetVisibility(nameApproved = false))
        assertEquals("pending", note("aptal rehber").targetVisibility())
        assertEquals("public", note("aptal rehber", review = "approved").targetVisibility())
        assertEquals("rejected", note("siktir").targetVisibility())
        assertEquals("private", note("siktir", public = false).targetVisibility())
        // Kaldırılan anı gizli/açık çevrilerek denetimden kaçırılamaz
        assertEquals("rejected", note("Galata", public = false, review = "rejected").targetVisibility())
        assertEquals("pending", note("Galata", review = "rejected").targetVisibility())
    }

    @Test
    fun toEntity_mapsReview() {
        fun e(v: String, t: String = "Galata") = NoteNetwork(id = "1", title = t, visibility = v).toEntity()
        assertEquals(true to "pending", e("pending").let { it.isPublic to it.review })
        assertEquals(false to "rejected", e("rejected").let { it.isPublic to it.review })
        assertEquals(true to "", e("public").let { it.isPublic to it.review })
        assertEquals(true to "approved", e("public", "aptal rehber").let { it.isPublic to it.review })
    }
}
