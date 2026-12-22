package com.example.geonote.data.repository

import com.example.geonote.data.model.PublicNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteSortingTest {

    // Merkez: Galata
    private val centerLat = 41.0256
    private val centerLng = 28.9742

    private fun note(id: String, lat: Double, lng: Double, helpful: Long = 0) = PublicNote(
        id = id, title = id, description = "", latitude = lat, longitude = lng,
        timestamp = 0L, ownerId = "u", ownerName = "Ad", helpfulCount = helpful
    )

    private val karakoy = note("karakoy", 41.0221, 28.9770)
    private val kadikoy = note("kadikoy", 40.9909, 29.0303)

    @Test
    fun nearest_ordersByDistanceFromCenter() {
        val result = sortPublicNotes(listOf(kadikoy, karakoy), centerLat, centerLng, SortMode.NEAREST)
        assertEquals(listOf("karakoy", "kadikoy"), result.map { it.id })
    }

    @Test
    fun mostHelpful_ordersByCountThenDistance() {
        val a = note("far-5", 40.9909, 29.0303, 5)
        val b = note("near-5", 41.0221, 28.9770, 5)
        val c = note("near-9", 41.0230, 28.9780, 9)
        val d = note("near-1", 41.0225, 28.9775, 1)
        val result = sortPublicNotes(listOf(a, b, d, c), centerLat, centerLng, SortMode.MOST_HELPFUL)
        assertEquals(listOf("near-9", "near-5", "far-5", "near-1"), result.map { it.id })
    }

    @Test
    fun emptyList_staysEmpty() {
        assertTrue(sortPublicNotes(emptyList(), centerLat, centerLng, SortMode.NEAREST).isEmpty())
        assertTrue(sortPublicNotes(emptyList(), centerLat, centerLng, SortMode.MOST_HELPFUL).isEmpty())
    }

    @Test
    fun merge_duplicatesAcrossBoundsCollapse() {
        val r = mergeAreaResults(listOf(listOf(karakoy), listOf(karakoy, kadikoy)), centerLat, centerLng, 50_000.0)
        assertEquals(listOf("karakoy", "kadikoy"), r.map { it.id })
    }

    @Test
    fun merge_dropsNotesOutsideRadius() {
        val r = mergeAreaResults(listOf(listOf(karakoy, kadikoy)), centerLat, centerLng, 2_000.0)
        assertEquals(listOf("karakoy"), r.map { it.id })
    }

    @Test
    fun merge_truncationKeepsNearest() {
        val r = mergeAreaResults(listOf(listOf(kadikoy), listOf(karakoy)), centerLat, centerLng, 50_000.0, max = 1)
        assertEquals(listOf("karakoy"), r.map { it.id })
    }
}
