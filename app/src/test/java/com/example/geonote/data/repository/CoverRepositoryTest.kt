package com.example.geonote.data.repository

import com.example.geonote.data.datasource.remote.CoverChange
import com.example.geonote.data.local.MIGRATION_2_3_SQL
import com.example.geonote.data.model.NoteEntity
import com.example.geonote.data.model.UserProfile
import com.example.geonote.data.model.toEntity
import com.example.geonote.data.model.toNetwork
import com.example.geonote.data.model.toOwnerWriteMap
import com.example.geonote.data.model.NoteNetwork
import com.example.geonote.testing.FakeAuthRepository
import com.example.geonote.testing.FakeCoverStore
import com.example.geonote.testing.FakeLocalDataSource
import com.example.geonote.testing.FakeRemoteDataSource
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverRepositoryTest {

    private val local = FakeLocalDataSource()
    private val remote = FakeRemoteDataSource()
    private val covers = FakeCoverStore()
    private val auth = FakeAuthRepository().apply {
        currentUserId = "u1"
        profile = UserProfile("u1", "Ayşe")
    }
    private val repo = GeoNoteRepositoryImpl(local, remote, auth, covers)

    private val full = byteArrayOf(1, 2, 3)
    private fun note(thumb: String = "", version: Long = 0) = NoteEntity(
        id = "n1", title = "t", description = "d", latitude = 41.0, longitude = 29.0,
        ownerId = "u1", thumb = thumb, photoVersion = version
    )

    @Test
    fun writeMap_withThumb_containsIt() {
        assertEquals("abc", note(thumb = "abc").toNetwork("A").toOwnerWriteMap()["thumb"])
    }

    @Test
    fun writeMap_withoutThumb_deletesField() {
        assertTrue(note().toNetwork("A").toOwnerWriteMap()["thumb"] is FieldValue)
    }

    @Test
    fun remoteNote_keepsThumb() {
        val entity = NoteNetwork(id = "n1", thumb = "abc").toEntity()
        assertEquals("abc", entity.thumb)
        assertEquals(1L, entity.photoVersion)
        assertEquals(0L, NoteNetwork(id = "n2").toEntity().photoVersion)
    }

    @Test
    fun save_replace_writesFileThumbAndUploads() = runTest {
        repo.insertNote(note(), PhotoChange.Replace(full, "TH"))
        val saved = local.getNoteById("n1")!!
        assertEquals("TH", saved.thumb)
        assertEquals(1L, saved.photoVersion)
        assertArrayEquals(full, covers.files["n1"])
        assertArrayEquals(full, (remote.coverChanges.single() as CoverChange.Put).jpeg)
        assertTrue(saved.isSynced)
    }

    @Test
    fun slowPhotoUpload_isNotCutAtTextTimeout() = runTest {
        remote.beforeAdd = { kotlinx.coroutines.delay(30_000L) }
        repo.insertNote(note(), PhotoChange.Replace(full, "TH"))
        assertTrue(local.getNoteById("n1")!!.isSynced)
    }

    @Test
    fun slowTextUpload_stillTimesOutEarly() = runTest {
        remote.beforeAdd = { kotlinx.coroutines.delay(30_000L) }
        repo.insertNote(note())
        assertFalse(local.getNoteById("n1")!!.isSynced)
    }

    @Test
    fun save_remove_deletesFileAndMedia() = runTest {
        covers.files["n1"] = full
        repo.insertNote(note(thumb = "TH", version = 1), PhotoChange.Remove)
        val saved = local.getNoteById("n1")!!
        assertEquals("", saved.thumb)
        assertEquals(2L, saved.photoVersion)
        assertNull(covers.files["n1"])
        assertEquals(CoverChange.Delete, remote.coverChanges.single())
    }

    @Test
    fun save_withoutPhoto_doesNotTouchMedia() = runTest {
        repo.insertNote(note())
        assertEquals(CoverChange.Keep, remote.coverChanges.single())
    }

    @Test
    fun sync_pulledNoteWithoutLocalFile_keepsRemoteMedia() = runTest {
        repo.insertNote(note(thumb = "TH", version = 1))
        assertEquals(CoverChange.Keep, remote.coverChanges.single())
    }

    @Test
    fun sync_photoChangedDuringUpload_staysUnsynced() = runTest {
        remote.beforeAdd = { local.insertNote(local.getNoteById("n1")!!.copy(photoVersion = 9)) }
        repo.insertNote(note(), PhotoChange.Replace(full, "TH"))
        assertFalse(local.getNoteById("n1")!!.isSynced)
    }

    @Test
    fun delete_removesCoverAndMedia() = runTest {
        covers.files["n1"] = full
        repo.deleteNote(note(thumb = "TH", version = 1))
        assertNull(covers.files["n1"])
        assertEquals(listOf("n1" to true), remote.deletedWithPhoto)
    }

    @Test
    fun signOut_clearsCovers() = runTest {
        covers.files["n1"] = full
        repo.signOut()
        assertTrue(covers.files.isEmpty())
    }

    @Test
    fun loadCover_prefersLocal_elseFetchesAndCaches() = runTest {
        local.insertNote(note(thumb = "TH", version = 1))
        remote.covers["n1"] = full
        assertArrayEquals(full, repo.loadCover("n1"))
        assertArrayEquals(full, covers.files["n1"])
        remote.covers.clear()
        assertArrayEquals(full, repo.loadCover("n1"))
    }

    @Test
    fun loadCover_missingRemote_isNull() = runTest {
        local.insertNote(note(thumb = "TH", version = 1))
        assertNull(repo.loadCover("n1"))
    }

    @Test
    fun migrationDefaults_matchEntity() {
        val entity = NoteEntity(title = "", description = "", latitude = 0.0, longitude = 0.0)
        assertEquals("", entity.thumb)
        assertEquals(0L, entity.photoVersion)
        val sql = MIGRATION_2_3_SQL.joinToString("\n")
        assertTrue(sql.contains("ADD COLUMN thumb TEXT NOT NULL DEFAULT ''"))
        assertTrue(sql.contains("ADD COLUMN photoVersion INTEGER NOT NULL DEFAULT 0"))
    }
}
