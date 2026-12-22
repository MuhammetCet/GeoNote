package com.example.geonote.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteMappingTest {

    @Test
    fun toNetwork_publicNote_setsVisibilityAndGeohash() {
        val n = NoteEntity(
            id = "1", title = "t", description = "d",
            latitude = 41.0256, longitude = 28.9742,
            ownerId = "u1", isPublic = true
        ).toNetwork(ownerName = "Ayşe")
        assertEquals("public", n.visibility)
        assertEquals("u1", n.ownerId)
        assertEquals("Ayşe", n.ownerName)
        assertTrue(n.geohash.startsWith("sxk9"))
    }

    @Test
    fun toNetwork_defaultIsPrivate() {
        val n = NoteEntity(id = "1", title = "t", description = "d", latitude = 41.0, longitude = 29.0).toNetwork()
        assertEquals("private", n.visibility)
        assertEquals("", n.ownerName)
    }

    @Test
    fun toEntity_mapsVisibilityOwnerAndSyncFlag() {
        val e = NoteNetwork(id = "1", ownerId = "u1", visibility = "public").toEntity()
        assertTrue(e.isPublic)
        assertEquals("u1", e.ownerId)
        assertTrue(e.isSynced)
        assertFalse(NoteNetwork(id = "2", visibility = "private").toEntity().isPublic)
    }

    @Test
    fun ownerWriteMap_excludesUnhelpfulCount() {
        val m = NoteNetwork(id = "1", unhelpfulCount = 3).toOwnerWriteMap()
        assertFalse(m.containsKey("unhelpfulCount"))
    }

    @Test
    fun toPublicNote_mapsUnhelpfulCount() {
        assertEquals(3L, NoteNetwork(id = "1", helpfulCount = 5, unhelpfulCount = 3).toPublicNote().unhelpfulCount)
    }

    @Test
    fun ownerWriteMap_excludesHelpfulCount() {
        val m = NoteNetwork(id = "1", helpfulCount = 5).toOwnerWriteMap()
        assertFalse(m.containsKey("helpfulCount"))
        assertEquals("1", m["id"])
    }
}
