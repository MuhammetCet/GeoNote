package com.example.geonote.data.repository

import com.example.geonote.data.model.NoteEntity
import com.example.geonote.data.model.NoteNetwork
import com.example.geonote.data.model.UserProfile
import com.example.geonote.testing.FakeAuthRepository
import com.example.geonote.testing.FakeLocalDataSource
import com.example.geonote.testing.FakeRemoteDataSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GeoNoteRepositoryImplTest {

    private lateinit var local: FakeLocalDataSource
    private lateinit var remote: FakeRemoteDataSource
    private lateinit var auth: FakeAuthRepository
    private lateinit var repo: GeoNoteRepositoryImpl

    @Before
    fun setUp() {
        local = FakeLocalDataSource()
        remote = FakeRemoteDataSource()
        auth = FakeAuthRepository().apply {
            currentUserId = "u1"
            profile = UserProfile("u1", "Ayşe")
        }
        repo = GeoNoteRepositoryImpl(local, remote, auth, com.example.geonote.testing.FakeCoverStore())
    }

    private fun note(id: String = "n1", ownerId: String = "", isPublic: Boolean = false, isSynced: Boolean = false) =
        NoteEntity(id = id, title = "t", description = "d", latitude = 41.0, longitude = 29.0,
            ownerId = ownerId, isPublic = isPublic, isSynced = isSynced)

    @Test
    fun insertNote_withoutUser_insertsNothing() = runTest {
        auth.currentUserId = null
        assertTrue(repo.insertNote(note()).isFailure)
        assertTrue(local.notes.value.isEmpty())
        assertTrue(remote.uploaded.isEmpty())
    }

    @Test
    fun getAllNotes_withoutUser_isEmpty() = runTest {
        local.insertNote(note(ownerId = ""))
        auth.currentUserId = null
        assertTrue(repo.getAllNotes().first().isEmpty())
    }

    @Test
    fun insertNote_stampsCurrentOwner() = runTest {
        auth.profile = null // yükleme atlansın, yerel kayıt kalsın
        repo.insertNote(note())
        val saved = local.getNoteById("n1")!!
        assertEquals("u1", saved.ownerId)
        assertFalse(saved.isSynced)
    }

    @Test
    fun sync_uploadsWithOwnerName() = runTest {
        local.insertNote(note(ownerId = "u1", isPublic = true))
        repo.syncUsyncedNotes()
        assertEquals(1, remote.uploaded.size)
        assertEquals("Ayşe", remote.uploaded[0].ownerName)
        assertEquals("public", remote.uploaded[0].visibility)
        assertTrue(local.getNoteById("n1")!!.isSynced)
    }

    @Test
    fun sync_withoutProfileName_uploadsNothing() = runTest {
        auth.profile = null
        local.insertNote(note(ownerId = "u1"))
        repo.syncUsyncedNotes()
        assertTrue(remote.uploaded.isEmpty())
        assertFalse(local.getNoteById("n1")!!.isSynced)
    }

    @Test
    fun sync_displayNameThrows_notesStayUnsynced() = runTest {
        auth.displayNameError = RuntimeException("ağ yok")
        local.insertNote(note(ownerId = "u1"))
        repo.syncUsyncedNotes()
        assertTrue(remote.uploaded.isEmpty())
        assertFalse(local.getNoteById("n1")!!.isSynced)
    }

    @Test
    fun sync_notLoggedIn_doesNothing() = runTest {
        auth.currentUserId = null
        local.insertNote(note(ownerId = "u1"))
        repo.syncUsyncedNotes()
        assertTrue(remote.uploaded.isEmpty())
        assertTrue(remote.getMyNotesCalls.isEmpty())
    }

    @Test
    fun editingNote_resetsSyncAndSendsNewVisibility() = runTest {
        local.insertNote(note(ownerId = "u1", isPublic = true, isSynced = true))
        auth.profile = null // yükleme olmasın, yalnız yerel durum görülsün
        repo.insertNote(note(ownerId = "u1", isPublic = false, isSynced = true))
        assertFalse(local.getNoteById("n1")!!.isSynced)

        auth.profile = UserProfile("u1", "Ayşe")
        repo.syncUsyncedNotes()
        assertEquals("private", remote.uploaded.last().visibility)
    }

    private fun cloud(id: String, title: String = "t") = com.example.geonote.data.model.NoteNetwork(
        id = id, title = title, description = "d", latitude = 41.0, longitude = 29.0, ownerId = "u1")

    @Test
    fun download_appliesEditsAndDeletesFromOtherDevice() = runTest {
        local.insertNote(note("a", "u1", isSynced = true))
        local.insertNote(note("b", "u1", isSynced = true))
        remote.myNotes = listOf(cloud("a", "yeni"))
        remote.fromServer = true
        repo.syncUsyncedNotes()
        assertEquals("yeni", local.getNoteById("a")!!.title)
        assertEquals(null, local.getNoteById("b"))
    }

    @Test
    fun download_fromCache_neverDeletesOrOverwrites() = runTest {
        local.insertNote(note("a", "u1", isSynced = true))
        local.insertNote(note("b", "u1", isSynced = true))
        remote.myNotes = listOf(cloud("a", "eski"))
        repo.syncUsyncedNotes()
        assertEquals("t", local.getNoteById("a")!!.title)
        assertEquals(2, local.notes.value.size)
    }

    @Test
    fun download_keepsEditMadeDuringDownload() = runTest {
        local.insertNote(note("a", "u1", isSynced = true))
        local.insertNote(note("b", "u1", isSynced = true))
        remote.myNotes = listOf(cloud("a", "bulut"))
        remote.fromServer = true
        remote.onGetMyNotes = {
            local.insertNote(note("a", "u1").copy(title = "telefon"))
            local.insertNote(note("b", "u1").copy(title = "telefon"))
        }
        repo.syncUsyncedNotes()
        assertEquals(listOf("telefon", "telefon"), local.notes.value.map { it.title })
    }

    @Test
    fun download_onlyRequestsMyNotes() = runTest {
        repo.syncUsyncedNotes()
        assertEquals(listOf("u1"), remote.getMyNotesCalls)
    }

    @Test
    fun onLoggedIn_claimsOrphansThenUploads() = runTest {
        local.insertNote(note(ownerId = ""))
        repo.onLoggedIn()
        assertEquals("u1", local.getNoteById("n1")!!.ownerId)
        assertEquals("u1", remote.uploaded.single().ownerId)
        assertTrue(local.getNoteById("n1")!!.isSynced)
    }

    @Test
    fun signOut_clearsLocalNotes() = runTest {
        local.insertNote(note(ownerId = "u1"))
        var wipedBeforeSignOut = false
        auth.onSignOut = { wipedBeforeSignOut = local.notes.value.isEmpty() }
        repo.signOut()
        assertTrue(local.notes.value.isEmpty())
        assertTrue(wipedBeforeSignOut)
        assertTrue(repo.getAllNotes().first().isEmpty())
        assertEquals(1, auth.signOutCalls)
    }

    @Test
    fun sync_oneNoteFails_othersStillUploaded() = runTest {
        local.insertNote(note(id = "bad", ownerId = "u1"))
        local.insertNote(note(id = "good", ownerId = "u1"))
        remote.failingIds = setOf("bad")
        repo.syncUsyncedNotes()
        assertEquals(listOf("good"), remote.uploaded.map { it.id })
        assertTrue(local.getNoteById("good")!!.isSynced)
        assertFalse(local.getNoteById("bad")!!.isSynced)
    }

    @Test
    fun onLoggedIn_localErrorDoesNotThrow() = runTest {
        val broken = object : com.example.geonote.data.datasource.local.LocalDataSource by local {
            override suspend fun claimOrphanNotes(ownerId: String) = throw IllegalStateException("room")
        }
        GeoNoteRepositoryImpl(broken, remote, auth, com.example.geonote.testing.FakeCoverStore()).onLoggedIn()
    }

    @Test
    fun download_insertsMissing_keepsLocal_skipsDeleted() = runTest {
        local.insertNote(note(id = "local", ownerId = "u1").copy(title = "yerel", isSynced = true))
        local.insertNote(note(id = "gone", ownerId = "u1", isSynced = true))
        repo.deleteNote(local.getNoteById("gone")!!)
        remote.myNotes = listOf(
            NoteNetwork(id = "new", title = "bulut", ownerId = "u1", visibility = "public"),
            NoteNetwork(id = "local", title = "bulut", ownerId = "u1"),
            NoteNetwork(id = "gone", title = "bulut", ownerId = "u1")
        )
        repo.syncUsyncedNotes()
        val new = local.getNoteById("new")!!
        assertEquals("u1", new.ownerId)
        assertTrue(new.isSynced)
        assertTrue(new.isPublic)
        assertEquals("yerel", local.getNoteById("local")!!.title)
        assertEquals(null, local.getNoteById("gone"))
    }

    @Test
    fun edit_duringUpload_staysUnsynced_andNextSyncSendsEdited() = runTest {
        local.insertNote(note(ownerId = "u1", isPublic = true))
        var first = true
        remote.beforeAdd = {
            if (first) {
                first = false
                // Kullanıcı yükleme sürerken notu özel yapıp kaydetti
                local.insertNote(local.getNoteById("n1")!!.copy(isPublic = false, isSynced = false))
            }
        }
        repo.syncUsyncedNotes()
        assertFalse(local.getNoteById("n1")!!.isSynced)
        repo.syncUsyncedNotes()
        assertEquals("private", remote.uploaded.last().visibility)
        assertTrue(local.getNoteById("n1")!!.isSynced)
    }

    @Test
    fun sync_skipsNoteDeletedAfterListRead() = runTest {
        local.insertNote(note(id = "a", ownerId = "u1"))
        local.insertNote(note(id = "b", ownerId = "u1"))
        remote.beforeAdd = { if (it.id == "a") local.deleteNote(local.getNoteById("b")!!) }
        repo.syncUsyncedNotes()
        assertEquals(listOf("a"), remote.uploaded.map { it.id })
    }

    @Test
    fun deletedDuringUpload_remoteDeletedAgain() = runTest {
        local.insertNote(note(ownerId = "u1"))
        remote.beforeAdd = { local.deleteNote(local.getNoteById("n1")!!) }
        repo.syncUsyncedNotes()
        assertEquals(listOf("n1"), remote.deletedIds)
    }

    @Test
    fun markSyncedIfUnchanged_conditional() = runTest {
        local.insertNote(note(ownerId = "u1"))
        assertEquals(0, local.markSyncedIfUnchanged(note(ownerId = "u1").copy(title = "başka")))
        assertFalse(local.getNoteById("n1")!!.isSynced)
        assertEquals(1, local.markSyncedIfUnchanged(note(ownerId = "u1")))
        assertTrue(local.getNoteById("n1")!!.isSynced)
    }

    @Test
    fun signOut_abortsInFlightSync_insteadOfWaiting() = runTest {
        local.insertNote(note(ownerId = "u1"))
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        remote.beforeAdd = { gate.await() } // hiç tamamlanmaz (çevrimdışı)
        val sync = launch { repo.syncUsyncedNotes() }
        runCurrent()
        val out = launch { repo.signOut() }
        runCurrent()
        // Süren yükleme beklenmeden çıkış tamamlandı
        assertTrue(out.isCompleted)
        assertTrue(sync.isCompleted)
        assertEquals(1, auth.signOutCalls)
        assertTrue(local.notes.value.isEmpty())
        assertTrue(remote.uploaded.isEmpty())
    }

    @Test
    fun sync_firstUploadTimesOut_stopsInsteadOfTryingEveryNote() = runTest {
        (1..5).forEach { local.insertNote(note(id = "n$it", ownerId = "u1")) }
        var attempts = 0
        remote.beforeAdd = { attempts++; kotlinx.coroutines.awaitCancellation() }
        repo.syncUsyncedNotes()
        assertEquals(1, attempts)
        assertTrue(remote.getMyNotesCalls.isEmpty()) // çevrimdışı: indirme de denenmez
        assertEquals(15_000L, currentTime)           // 5x15 sn değil, tek bekleme
        assertEquals(5, local.countUnsynced("u1"))
    }

    @Test
    fun signOut_clearsFirestoreCache_afterAuthSignOut() = runTest {
        var authSignedOutAtClear = false
        remote.onClearCache = { authSignedOutAtClear = auth.signOutCalls == 1 }
        repo.signOut()
        assertEquals(1, remote.clearCacheCalls)
        assertTrue(authSignedOutAtClear)
    }

    @Test
    fun sync_worksAgainAfterSignOutAndLogin() = runTest {
        repo.signOut()
        auth.currentUserId = "u1"
        local.insertNote(note(ownerId = "u1"))
        repo.syncUsyncedNotes()
        assertEquals(1, remote.uploaded.size)
    }

    @Test
    fun suspiciousNote_isUploadedAsPending_andApprovalComesBack() = runTest {
        val text = "aptal rehber"
        repo.insertNote(note(isPublic = true).copy(title = text))
        assertEquals("pending", remote.uploaded.last().visibility)
        assertEquals("pending", local.getNoteById("n1")!!.review)
        // Yönetici onayladı: sonraki eşitlemede telefona yansır, fotoğraf vb. düzenleme onayı düşürmez
        remote.myNotes = listOf(remote.uploaded.last().copy(visibility = "public"))
        remote.fromServer = true
        repo.syncUsyncedNotes()
        val approved = local.getNoteById("n1")!!
        assertEquals("approved", approved.review)
        repo.insertNote(approved.copy(latitude = 40.0))
        assertEquals("public", remote.uploaded.last().visibility)
    }

    @Test
    fun unapprovedName_sendsPublicNotesToReview() = runTest {
        auth.nameApproved = false
        repo.insertNote(note(isPublic = true))
        assertEquals("pending", remote.uploaded.last().visibility)
    }

    @Test
    fun alreadyPublishedBannedNote_isTakenDownOnSync() = runTest {
        remote.myNotes = listOf(NoteNetwork(id = "x", title = "siktir", description = "", ownerId = "u1", visibility = "public"))
        remote.fromServer = true
        repo.syncUsyncedNotes()
        assertFalse(local.getNoteById("x")!!.isSynced)
        remote.myNotes = emptyList() // sunucu yeni durumu döndürene dek
        remote.fromServer = false
        repo.syncUsyncedNotes()
        assertEquals("rejected", remote.uploaded.last().visibility)
        assertEquals("rejected", local.getNoteById("x")!!.review)
    }
}
