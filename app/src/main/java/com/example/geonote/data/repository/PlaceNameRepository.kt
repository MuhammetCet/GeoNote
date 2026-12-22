package com.example.geonote.data.repository

// Koordinatın yakınındaki yerin okunabilir adı (ör. "Galata Kulesi, Beyoğlu, İstanbul").
// Bulunamazsa ya da internet yoksa null döner; uygulama o zaman sadece koordinatı gösterir.
interface PlaceNameRepository {
    suspend fun placeName(latitude: Double, longitude: Double): String?

    // Yazılan yer adını ("Kapadokya", "Galata Kulesi") koordinata çevirir; bulunamazsa null
    suspend fun searchPlace(query: String): PlaceSearchResult?

    // Yazarken öneri listesi için en fazla [max] eşleşme; hata/bulunamadıysa boş liste
    suspend fun searchPlaces(query: String, max: Int = 5): List<PlaceSearchResult>
}

data class PlaceSearchResult(val name: String, val latitude: Double, val longitude: Double)

// "12", "12/A", "No:1", "No: 12/A" gibi kapı numaraları yer adı sayılmaz
private val DOOR_NUMBER = Regex("^(no\\s*:?\\s*)?[\\d\\s/-]+[A-Za-z]?$", RegexOption.IGNORE_CASE)

// Google Plus Code ("WRFP+WX", "8GFJWRFP+WX") da yer adı sayılmaz
private val PLUS_CODE = Regex("^[23456789CFGHJMPQRVWX]{2,8}\\+[23456789CFGHJMPQRVWX]{2,3}$", RegexOption.IGNORE_CASE)

private fun isNotAName(s: String) = s.matches(DOOR_NUMBER) || s.matches(PLUS_CODE)

// Arama sonucunun görünen adı: adres, yazılanı içeriyorsa [area] aynen; içermiyorsa
// "Yazılan · alan" (yanlış görünen adı önler). [area] yoksa yalnız yazılan.
fun placeDisplayName(query: String, featureName: String?, area: String?): String {
    val tr = java.util.Locale("tr", "TR")
    val q = query.trim()
    val feature = featureName?.trim()?.takeIf { it.isNotEmpty() && !isNotAName(it) }
    if (area != null && feature != null && feature.lowercase(tr).contains(q.lowercase(tr))) return area
    val typed = q.replaceFirstChar { it.uppercase(tr) }
    return if (area == null) typed else "$typed · $area"
}

// Geocoder'ın verdiği adres parçalarından kısa bir yer adı kurar (saf fonksiyon, test edilebilir).
// Önce simge yapı/mekân adı (yoksa sokak), sonra ilçe, sonra il; boş ve tekrar edenler atlanır.
fun formatPlaceName(
    featureName: String?,
    thoroughfare: String?,
    subLocality: String?,
    subAdminArea: String?,
    locality: String?,
    adminArea: String?
): String? {
    fun String?.clean() = this?.trim()?.takeIf { it.isNotEmpty() }
    val feature = featureName.clean()?.takeUnless { isNotAName(it) }
    val primary = feature ?: thoroughfare.clean()
    val district = subAdminArea.clean() ?: locality.clean() ?: subLocality.clean()
    val parts = listOfNotNull(primary, district, adminArea.clean())
        .distinctBy { it.lowercase() }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
}
