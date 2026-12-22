package com.example.geonote.data.moderation

import java.util.Locale

// CLEAN: yayınlanır. SUSPICIOUS: yöneticinin onayını bekler. BANNED: hiç yayınlanmaz.
enum class Verdict { CLEAN, SUSPICIOUS, BANNED }

// Herkese açık metinler (anı, kullanıcı adı, profil) için Türkçe/İngilizce süzgeç.
// Yalnız kelimenin kendisi aranır: "klasik", "götürdü", "Sikkim", "seksen" gibi kelimelere takılmaz.
// Türkçe karaktersiz yazımda iki anlama gelebilenler ("sik sik gittik") BANNED değil SUSPICIOUS'tur.
//
// BANNED ve SUSPICIOUS desenleri firestore.rules içinde de aynen durur (ContentFilterTest denetler):
// biri değişirse öteki de değişmeli ve kurallar yeniden yayınlanmalı.
object ContentFilter {
    const val BANNED = "siktir[a-zçğıöşü]*|sikey[a-zçğıöşü]*|siker[a-zçğıöşü]*|sikim(i|e|in|iz|de|den)?|sikiş[a-zçğıöşü]*|sikece[kğg][a-zçğıöşü]*|sikik(ler)?|amk|amq|aq|amına|amını|amına ko[a-zçğıöşü]*|amina ko[yd][a-zçğıöşü]*|amınak[a-zçğıöşü]*|amcı[kğ][a-zçğıöşü]*|amcik[a-zçğıöşü]*|anan[ıi]z?[ıi]? sik[a-zçğıöşü]*|anas[ıi]n[ıi] sik[a-zçğıöşü]*|orospu[a-zçğıöşü]*|oruspu[a-zçğıöşü]*|orosbu[a-zçğıöşü]*|piç(i|e|in|ler|leri|lik|liği|sin|siniz)?|yarra[kğg][a-zçğıöşü]*|yarağ[a-zçğıöşü]*|yarak|göt(ü|e|ün|üm|ümü|üme|ünü|üne|ünüz|ler|leri|ten|lek|lekler)?|götveren[a-zçğıöşü]*|gotunu|gotune|gotveren[a-zçğıöşü]*|gotlek[a-zçğıöşü]*|ibne(ler|lik|si|yi|ye|nin|sin)?|kahpe[a-zçğıöşü]*|pezeven[kg][a-zçğıöşü]*|gavat(lar|lık)?|puşt(lar|luk|un)?|taşşa[kğ][a-zçğıöşü]*|dalyara[kğ][a-zçğıöşü]*|porno[a-zçğıöşü]*|fuck[a-zçğıöşü]*|motherfuck[a-zçğıöşü]*|bitch(es)?|assholes?|nigg(a|er)s?|cunts?"
    const val SUSPICIOUS = "sik|siki|sikti|sikis|sikise|amina|amın|amı|oç|oc|mk|pic|picler|gotu|pust|taşa[kğ][a-zçğıöşü]*|tasak(lar)?|fahişe[a-zçğıöşü]*|fahise[a-zçğıöşü]*|kancı[kğ][a-zçğıöşü]*|yavşa[kğ][a-zçğıöşü]*|yavsak[a-zçğıöşü]*|sürtü[kğ][a-zçğıöşü]*|surtuk[a-zçğıöşü]*|kaltak[a-zçğıöşü]*|bok|boku|boktan|boklu|şerefsiz[a-zçğıöşü]*|serefsiz[a-zçğıöşü]*|haysiyetsiz[a-zçğıöşü]*|namussuz[a-zçğıöşü]*|geri ?zekal[ıi][a-zçğıöşü]*|salak(lar|ça|lık)?|aptal(lar|ca|lık)?|dangalak[a-zçğıöşü]*|seks|seksi|seksüel[a-zçğıöşü]*|sex[a-zçğıöşü]*|erotik[a-zçğıöşü]*|escort[a-zçğıöşü]*|eskort[a-zçğıöşü]*|esrar|kokain[a-zçğıöşü]*|eroin[a-zçğıöşü]*|uyuşturucu[a-zçğıöşü]*|bahis|kumar|kumarhane[a-zçğıöşü]*|casino[a-zçğıöşü]*|geber[a-zçğıöşü]*|öldürece[kğ][a-zçğıöşü]*|tecavüz[a-zçğıöşü]*|zenci[a-zçğıöşü]*|shit[a-zçğıöşü]*|dick|pussy|porn|whore[a-zçğıöşü]*|slut[a-zçğıöşü]*"

    private const val LETTER = "[a-zçğıöşü]"
    private fun wordRegex(pattern: String) = Regex("(?<!$LETTER)($pattern)(?!$LETTER)")

    private val banned = wordRegex(BANNED)
    private val suspicious = wordRegex(SUSPICIOUS)

    // Harfleri ayırarak yazma: "s.i.k.t.i.r", "a m k", "o.ç"
    private val spelledOut =
        Regex("(?<!$LETTER)($LETTER(?:[.,*_\\-]{1,2}$LETTER)+|$LETTER(?:[\\s.,*_\\-]{1,2}$LETTER){2,})(?!$LETTER)")
    private val spelledWords = Regex("sik|siktir|amk|amq|aq|oç|piç|göt|ibne")
    private val separators = Regex("[\\s.,*_\\-]+")
    private val splitWord = Regex("(?<=$LETTER)[.*_\\-]+(?=$LETTER)")
    // Yıldızla kapatma: "s*ktir", "a**"
    private val masked = Regex("(?<!$LETTER)$LETTER{1,3}\\*+$LETTER{1,6}(?!$LETTER)")
    private val longRepeat = Regex("(.)\\1{2,}")

    // Kullanıcı adında bitişik yazılmış hâlleri de şüphelidir ("xxorospuxx")
    private val insideName = Regex("orospu|siktir|amcık|amcik|yarrak|pezevenk|götveren|gotveren|porno")

    fun check(text: String): Verdict {
        if (text.isBlank()) return Verdict.CLEAN
        // "I" hem ı hem i okunabilir: iki küçük harf çevirisi de denenir
        val forms = setOf(
            text.lowercase(Locale.ROOT).replace("i\u0307", "i"),
            text.lowercase(Locale("tr"))
        )
        val readable = forms + forms.map(::undoDigits) + forms.map { longRepeat.replace(it, "$1") }
        if (readable.any { banned.containsMatchIn(it) }) return Verdict.BANNED
        val hidden = forms.any { form ->
            masked.containsMatchIn(form) ||
                spelledOut.findAll(form).any { spelledWords.matches(separators.replace(it.value, "")) } ||
                banned.containsMatchIn(splitWord.replace(form, ""))
        }
        return if (hidden || readable.any { suspicious.containsMatchIn(it) }) Verdict.SUSPICIOUS else Verdict.CLEAN
    }

    fun check(vararg texts: String): Verdict = texts.map { check(it) }.maxOrNull() ?: Verdict.CLEAN

    fun checkName(name: String): Verdict {
        val verdict = check(name)
        if (verdict != Verdict.CLEAN) return verdict
        val joined = undoDigits(name.lowercase(Locale("tr"))).filter { it.isLetter() }
        return if (insideName.containsMatchIn(joined)) Verdict.SUSPICIOUS else Verdict.CLEAN
    }

    // Harf yerine rakam/simge: "s1kt1r" -> "siktir". Yalnız harf de içeren kelimelerde.
    private fun undoDigits(text: String): String = text.split(' ', '\n').joinToString(" ") { word ->
        if (word.none { it.isLetter() }) word
        else word.map { DIGITS[it] ?: it }.joinToString("")
    }

    private val DIGITS = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '@' to 'a', '$' to 's', '!' to 'i')
}
