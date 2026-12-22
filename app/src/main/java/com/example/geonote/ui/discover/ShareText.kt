package com.example.geonote.ui.discover

// Paylaşılacak anının içeriği. Bilerek koordinat, e-posta ya da uid alanı yoktur.
class ShareRequest(
    val title: String,
    val place: String?,
    val description: String,
    val author: String,
    val photo: ByteArray?
)

private const val SNIPPET_LENGTH = 140

fun shareText(title: String, place: String?): String {
    val name = title.trim().ifEmpty { "Bir anı" }
    val where = place?.trim().orEmpty()
    val first = if (where.isEmpty()) "\"$name\"" else "\"$name\" — $where"
    return "$first\nGeoNote'ta paylaşıldı"
}

// Karttaki metin: tek satıra indirilir, en fazla 140 karakter
fun shareSnippet(description: String): String {
    val flat = description.trim().replace(Regex("\\s+"), " ")
    return if (flat.length <= SNIPPET_LENGTH) flat else flat.take(SNIPPET_LENGTH).trimEnd() + "…"
}
