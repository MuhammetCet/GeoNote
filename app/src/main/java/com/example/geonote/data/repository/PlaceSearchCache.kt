package com.example.geonote.data.repository

import java.util.Locale

// Süresi dolan ve en az kullanılanı atan küçük bellek içi önbellek (saf sınıf, saat dışarıdan verilir).
class TimedLruCache<K, V>(
    private val maxSize: Int,
    private val ttlMillis: Long,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private class Entry<V>(val value: V, val storedAt: Long)

    private val map = object : LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Entry<V>>?) = size > maxSize
    }

    @Synchronized
    fun get(key: K): V? {
        val entry = map[key] ?: return null
        if (clock() - entry.storedAt >= ttlMillis) {
            map.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: K, value: V) {
        map[key] = Entry(value, clock())
    }

    @get:Synchronized
    val size: Int get() = map.size
}

private val TR = Locale("tr", "TR")

// Önbellek anahtarı: kırp, Türkçe küçük harf, ardışık boşlukları teke indir
fun normalizeQuery(query: String): String =
    query.trim().lowercase(TR).replace(Regex("\\s+"), " ")

// Koordinat anahtarı: ~11 m hassasiyet (4 ondalık)
fun coordKey(lat: Double, lng: Double): String =
    String.format(Locale.US, "%.4f,%.4f", lat, lng)

private const val TURKISH_LETTERS = "çğıöşüÇĞİÖŞÜ"

// Türkçe harfsiz yazılan sorgu için en fazla 2 Türkçe yazım adayı ("anitkabir" -> "anıtkabir").
// Sorguda zaten Türkçe harf varsa boş döner.
fun turkishVariants(query: String): List<String> {
    val q = query.trim()
    if (q.isEmpty() || q.any { it in TURKISH_LETTERS }) return emptyList()
    val lower = q.lowercase(TR)
    val lastI = lower.lastIndexOf('i')
    val firstVariant = buildString {
        lower.forEachIndexed { index, c ->
            // Birden çok "i" varsa sonuncusu çoğunlukla i kalır (anıtkabir); tek "i" ise ı olur
            append(if (c == 'i' && (index != lastI || lower.count { it == 'i' } == 1)) 'ı' else c)
        }
    }
    val full = lower.map {
        when (it) {
            'i' -> 'ı'; 'o' -> 'ö'; 'u' -> 'ü'; 's' -> 'ş'; 'c' -> 'ç'; 'g' -> 'ğ'; else -> it
        }
    }.joinToString("")
    return listOf(firstVariant, full).filter { it != lower }.distinct().take(2)
}
