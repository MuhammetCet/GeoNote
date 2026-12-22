package com.example.geonote.testing

import com.example.geonote.data.repository.PlaceNameRepository
import com.example.geonote.data.repository.PlaceSearchResult
import kotlinx.coroutines.CompletableDeferred

class FakePlaceNameRepository(var result: String? = "Galata Kulesi, Beyoğlu, İstanbul") : PlaceNameRepository {
    val calls = mutableListOf<Pair<Double, Double>>()
    var gate: CompletableDeferred<Unit>? = null
    override suspend fun placeName(latitude: Double, longitude: Double): String? {
        calls += latitude to longitude
        gate?.await()
        return result
    }

    var searchResult: PlaceSearchResult? = PlaceSearchResult("Göreme, Nevşehir", 38.6431, 34.8289)
    val searches = mutableListOf<String>()
    override suspend fun searchPlace(query: String): PlaceSearchResult? {
        searches += query
        return searchResult
    }

    var searchResults: List<PlaceSearchResult> = emptyList()
    val listSearches = mutableListOf<String>()
    override suspend fun searchPlaces(query: String, max: Int): List<PlaceSearchResult> {
        listSearches += query
        return searchResults
    }
}
