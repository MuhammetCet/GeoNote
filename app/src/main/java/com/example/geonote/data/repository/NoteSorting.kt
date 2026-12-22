package com.example.geonote.data.repository

import com.example.geonote.data.model.PublicNote
import com.firebase.geofire.GeoFireUtils
import com.firebase.geofire.GeoLocation

enum class SortMode { NEAREST, MOST_HELPFUL }

// İki nokta arası metre cinsinden uzaklık
fun distanceBetweenMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double =
    GeoFireUtils.getDistanceBetween(GeoLocation(lat1, lng1), GeoLocation(lat2, lng2))

// Merkeze metre cinsinden uzaklık
fun distanceMeters(note: PublicNote, centerLat: Double, centerLng: Double): Double =
    distanceBetweenMeters(note.latitude, note.longitude, centerLat, centerLng)

fun sortPublicNotes(
    notes: List<PublicNote>,
    centerLat: Double,
    centerLng: Double,
    mode: SortMode
): List<PublicNote> {
    val byDistance = compareBy<PublicNote> { distanceMeters(it, centerLat, centerLng) }
    return when (mode) {
        SortMode.NEAREST -> notes.sortedWith(byDistance)
        // Faydalı sayısı çoktan aza; eşitlikte yakın olan önce
        SortMode.MOST_HELPFUL -> notes.sortedWith(compareByDescending<PublicNote> { it.helpfulCount }.then(byDistance))
    }
}

// Sınır sorgularının sonuçlarını birleştirir: tekrarları at, yarıçap dışını ele, yakından uzağa sırala, kırp.
fun mergeAreaResults(
    results: List<List<PublicNote>>,
    centerLat: Double,
    centerLng: Double,
    radiusMeters: Double,
    max: Int = 50
): List<PublicNote> = results.flatten()
    .distinctBy { it.id }
    .filter { distanceMeters(it, centerLat, centerLng) <= radiusMeters }
    .sortedBy { distanceMeters(it, centerLat, centerLng) }
    .take(max)
