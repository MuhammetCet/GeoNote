package com.example.geonote.ui.discover

import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.repository.SortMode

sealed class DiscoverState {
    data object Idle : DiscoverState()
    data object Loading : DiscoverState()
    data class Loaded(
        val notes: List<PublicNote>, val mode: SortMode,
        // Harita merkezinden metre cinsinden uzaklık (not id -> metre)
        val distances: Map<String, Double> = emptyMap()
    ) : DiscoverState()
    data object Empty : DiscoverState()
    data class Error(val message: String) : DiscoverState()
}

// 1000 m altı 10 m'ye yuvarlanır; 1-10 km arası bir ondalık; 10 km üstü tam sayı
fun formatDistance(meters: Double): String {
    if (meters < 1000) {
        val rounded = (Math.round(meters / 10.0) * 10).toInt()
        if (rounded < 1000) return "$rounded m"
    }
    val km = meters / 1000.0
    return if (km >= 10) "${Math.round(km)} km"
    else String.format(java.util.Locale("tr", "TR"), "%.1f km", km)
}
