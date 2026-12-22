package com.example.geonote.data.repository

// Seçilen fotoğrafı profil için hazırlar: ortadan kare kırpar, 256x256'ya küçültür,
// JPEG olarak sıkıştırıp Base64 metne çevirir. Okunamazsa null döner.
// (Firebase Storage ücretli plan istediği için küçük fotoğraf Firestore'da profil belgesinde tutulur.)
interface PhotoEncoder {
    suspend fun encodeProfilePhoto(uri: String): String?

    // Anı kapağı: en-boy oranı korunur; okunamazsa null
    suspend fun encodeCover(uri: String): CoverPhoto?
}

// full: en uzun kenarı en çok 1080 px JPEG; thumb: ~160 px JPEG'in Base64 hâli
class CoverPhoto(val full: ByteArray, val thumb: String)

// En uzun kenar maxLong'u aşmayacak boyut; oran korunur, büyütme yapılmaz
fun fitWithin(width: Int, height: Int, maxLong: Int): Pair<Int, Int> {
    val long = maxOf(width, height)
    if (long <= maxLong) return width to height
    val scale = maxLong.toDouble() / long
    return maxOf(1, Math.round(width * scale).toInt()) to maxOf(1, Math.round(height * scale).toInt())
}

// NO_WRAP Base64 metninin uzunluğu
fun base64Length(byteCount: Int): Int = (byteCount + 2) / 3 * 4

data class SquareCrop(val x: Int, val y: Int, val size: Int)

// Dikdörtgen görselin ortasındaki en büyük kare
fun centerSquare(width: Int, height: Int): SquareCrop {
    val size = minOf(width, height)
    return SquareCrop(x = (width - size) / 2, y = (height - size) / 2, size = size)
}

// Büyük fotoğrafı belleğe sığdırmak için okuma sırasında kaç kat küçültüleceği (2'nin kuvveti)
fun decodeSampleSize(shortSide: Int, target: Int): Int {
    var sample = 1
    while (shortSide / (sample * 2) >= target) sample *= 2
    return sample
}
