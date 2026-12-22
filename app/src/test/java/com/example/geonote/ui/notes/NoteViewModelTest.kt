package com.example.geonote.ui.notes

import androidx.lifecycle.SavedStateHandle
import com.example.geonote.MainDispatcherRule
import com.example.geonote.data.model.NoteEntity
import com.example.geonote.data.repository.PhotoChange
import com.example.geonote.data.repository.PlaceSearchResult
import com.example.geonote.testing.FakeAuthRepository
import com.example.geonote.testing.FakeGeoNoteRepository
import com.example.geonote.testing.FakePlaceNameRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NoteViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule()

    private val repo = FakeGeoNoteRepository()
    private val encoder = com.example.geonote.testing.FakePhotoEncoder()
    private val auth = FakeAuthRepository()
    private val places = FakePlaceNameRepository()
    private val mapSettings = com.example.geonote.testing.FakeMapSettingsRepository()

    init { auth.currentUserId = "u1" }

    private fun vm(noteId: String? = null) = NoteViewModel(
        repo, auth, places, mapSettings, encoder, SavedStateHandle(if (noteId == null) emptyMap() else mapOf("noteId" to noteId))
    )

    @Test
    fun mapType_defaultsNormal_andToggles() {
        val v = vm()
        assertEquals(com.example.geonote.data.repository.MapType.NORMAL, v.mapType.value)
        v.toggleMapType()
        assertEquals(com.example.geonote.data.repository.MapType.HYBRID, v.mapType.value)
        v.toggleMapType()
        assertEquals(com.example.geonote.data.repository.MapType.NORMAL, v.mapType.value)
        assertEquals(2, mapSettings.saved.size)
    }

    @Test
    fun retryNotes_afterLoadError_showsList() {
        repo.allNotesError = IllegalStateException("db")
        val v = vm()
        assertTrue(v.noteStateVisible.value is NoteState.Error)
        repo.allNotesError = null
        repo.allNotes = listOf(NoteEntity(id = "n1", title = "Ankara", description = "", latitude = 0.0, longitude = 0.0, timestamp = 1L))
        v.retryNotes()
        val state = v.noteStateVisible.value
        assertTrue(state is NoteState.Success)
        assertEquals(1, (state as NoteState.Success).noteList.size)
    }

    @Test
    fun privateSave_succeeds() {
        val ok = vm().saveNote("b", "a", 1.0, 2.0)
        assertTrue(ok)
        assertEquals(1, repo.inserted.size)
        assertFalse(repo.inserted[0].isPublic)
    }

    @Test
    fun publicUnverified_isRejected() = runTest(UnconfinedTestDispatcher()) {
        auth.isEmailVerified = false
        val model = vm()
        var error: String? = null
        val job = launch { error = model.saveError.first() }
        val ok = model.saveNote("Galata", "a", 1.0, 2.0, isPublic = true)
        job.join()
        assertFalse(ok)
        assertEquals("Herkese açık paylaşmak için önce e-postanı doğrula (Profil sekmesi).", error)
        assertTrue(repo.inserted.isEmpty())
    }

    @Test
    fun publicWithoutLocation_emitsConsentRequest() = runTest(UnconfinedTestDispatcher()) {
        auth.isEmailVerified = true
        val model = vm()
        var asked = false
        val job = launch { model.askLocationConsent.first(); asked = true }
        val ok = model.saveNote("Galata", "a", 0.0, 0.0, isPublic = true)
        job.join()
        assertFalse(ok)
        assertTrue(asked)
        assertTrue(repo.inserted.isEmpty())
    }

    @Test
    fun placeSearch_debouncesAndPublishesResults() = runTest(UnconfinedTestDispatcher()) {
        places.searchResults = listOf(PlaceSearchResult("Anıtkabir, Ankara", 39.925, 32.836))
        val model = vm()
        model.searchPlaces("An")
        model.searchPlaces("Anıt")
        model.searchPlaces("Anıtkabir")
        assertTrue(model.placeSearching.value)
        assertTrue(places.listSearches.isEmpty())
        advanceTimeBy(400)
        assertEquals(listOf("Anıtkabir"), places.listSearches)
        assertEquals("Anıtkabir, Ankara", model.placeSuggestions.value.single().name)
        assertFalse(model.placeSearching.value)
    }

    @Test
    fun pickedPlace_showsPickedNameWithoutReverseLookup() = runTest(UnconfinedTestDispatcher()) {
        val model = vm()
        val pick = PlaceSearchResult("Anıtkabir, Ankara", 39.925, 32.836)
        model.onPlacePicked(pick)
        model.onLocationChanged(pick.latitude, pick.longitude)
        assertEquals(PlaceLookup.Found("Anıtkabir, Ankara"), model.placeLookup.value)
        assertTrue(places.calls.isEmpty())
    }

    @Test
    fun placeSearch_shortQueryClears() = runTest(UnconfinedTestDispatcher()) {
        places.searchResults = listOf(PlaceSearchResult("Anıtkabir, Ankara", 39.925, 32.836))
        val model = vm()
        model.searchPlaces("Anıtkabir")
        advanceTimeBy(400)
        assertEquals(1, model.placeSuggestions.value.size)
        model.searchPlaces("A")
        advanceTimeBy(400)
        assertTrue(model.placeSuggestions.value.isEmpty())
        assertFalse(model.placeSearching.value)
        assertEquals(1, places.listSearches.size)
    }

    @Test
    fun save_withoutSession_isRejectedWithMessage() = runTest(UnconfinedTestDispatcher()) {
        auth.currentUserId = null
        val model = vm()
        var error: String? = null
        val job = launch { error = model.saveError.first() }
        val ok = model.saveNote("b", "a", 1.0, 2.0)
        job.join()
        assertFalse(ok)
        assertEquals("Oturumun sona ermiş, tekrar giriş yap.", error)
        assertTrue(repo.inserted.isEmpty())
    }

    @Test
    fun save_repositoryFailure_emitsSessionMessage() = runTest(UnconfinedTestDispatcher()) {
        repo.insertResult = Result.failure(IllegalStateException("Oturum yok"))
        val model = vm()
        var error: String? = null
        val job = launch { error = model.saveError.first() }
        model.saveNote("b", "a", 1.0, 2.0)
        job.join()
        assertEquals("Oturumun sona ermiş, tekrar giriş yap.", error)
    }

    @Test
    fun location_survivesRecreationViaSavedState() {
        val handle = SavedStateHandle()
        val first = NoteViewModel(repo, auth, places, mapSettings, encoder, handle)
        assertFalse(first.hasLocation)
        first.setLocation(39.9, 32.8, manual = true)
        // Döndürme: aynı SavedStateHandle ile yeni ViewModel
        val second = NoteViewModel(repo, auth, places, mapSettings, encoder, handle)
        assertTrue(second.hasLocation)
        assertEquals(39.9, second.currentLatitude, 0.0)
        assertEquals(32.8, second.currentLongitude, 0.0)
        assertTrue(second.locationPickedManually)
    }

    @Test
    fun setLocation_autoDoesNotMarkManual() {
        val model = vm()
        model.setLocation(1.0, 2.0)
        assertFalse(model.locationPickedManually)
    }

    @Test
    fun publicVerifiedWithLocation_savesIsPublicTrue() {
        auth.isEmailVerified = true
        val ok = vm().saveNote("Galata", "a", 1.0, 2.0, isPublic = true)
        assertTrue(ok)
        assertTrue(repo.inserted.single().isPublic)
    }

    // --- Başlık kuralları ---

    private fun rejectedWith(title: String, isPublic: Boolean, expected: String) =
        runTest(UnconfinedTestDispatcher()) {
            auth.isEmailVerified = true
            val model = vm()
            var error: String? = null
            val job = launch { error = model.saveError.first() }
            val ok = model.saveNote(title, "a", 1.0, 2.0, isPublic = isPublic)
            job.join()
            assertFalse(ok)
            assertEquals(expected, error)
            assertTrue(repo.inserted.isEmpty())
        }

    @Test
    fun publicBlankTitle_isRejected() = rejectedWith(
        "  ", true,
        "Herkese açık anıların bir başlığı olmalı. Başlıksız anıyı yalnızca kendine (Sadece ben) kaydedebilirsin."
    )

    @Test
    fun publicFourLetterTitle_isRejected() {
        rejectedWith("Kaş!", true, "Başlık en az 5 harf olmalı.")
        rejectedWith("Ayas", true, "Başlık en az 5 harf olmalı.")
    }

    @Test
    fun publicFiveLetterTitle_isSaved() {
        auth.isEmailVerified = true
        assertTrue(vm().saveNote("Galata", "a", 1.0, 2.0, isPublic = true))
        assertEquals("Galata", repo.inserted.single().title)
    }

    @Test
    fun titleOver60_isRejected() =
        rejectedWith("a".repeat(61), false, "Başlık en fazla 60 karakter olabilir.")

    @Test
    fun privateBlankTitle_isSaved() {
        assertTrue(vm().saveNote("", "a", 1.0, 2.0))
        assertEquals(1, repo.inserted.size)
    }

    @Test
    fun editSave_keepsOriginalTimestamp() {
        repo.notesById["n1"] = NoteEntity(id = "n1", title = "x", description = "y",
            latitude = 1.0, longitude = 2.0, timestamp = 12345L)
        val ok = vm("n1").saveNote("x2", "y2", 1.0, 2.0)
        assertTrue(ok)
        assertEquals(12345L, repo.inserted.single().timestamp)
        assertEquals("n1", repo.inserted.single().id)
    }

    // --- Kaydedilmemiş değişiklik kontrolü ("Değişiklikler kaydedilsin mi?") ---

    @Test
    fun newNote_empty_hasNoUnsavedChanges() {
        assertFalse(vm().hasUnsavedChanges("", "  ", false, 41.0, 29.0))
    }

    @Test
    fun newNote_withText_hasUnsavedChanges() {
        assertTrue(vm().hasUnsavedChanges("Başlık", "", false, 0.0, 0.0))
        assertTrue(vm().hasUnsavedChanges("", "açıklama", false, 0.0, 0.0))
    }

    @Test
    fun newNote_onlyPublicSwitch_hasUnsavedChanges() {
        assertTrue(vm().hasUnsavedChanges("", "", true, 0.0, 0.0))
    }

    @Test
    fun editNote_unchanged_hasNoUnsavedChanges() {
        repo.notesById["n1"] = NoteEntity(id = "n1", title = "x", description = "y",
            latitude = 1.0, longitude = 2.0, isPublic = false)
        // Kenardaki boşluklar kayıtta da kırpıldığı için değişiklik sayılmaz
        assertFalse(vm("n1").hasUnsavedChanges(" x ", "y", false, 1.0, 2.0))
    }

    @Test
    fun editNote_changedTitleOrSwitch_hasUnsavedChanges() {
        repo.notesById["n1"] = NoteEntity(id = "n1", title = "x", description = "y",
            latitude = 1.0, longitude = 2.0, isPublic = false)
        val model = vm("n1")
        assertTrue(model.hasUnsavedChanges("x2", "y", false, 1.0, 2.0))
        assertTrue(model.hasUnsavedChanges("x", "y", true, 1.0, 2.0))
    }

    // --- Konumun yakınındaki yer adı ---

    @Test
    fun locationChanged_publishesFoundPlaceName() {
        val model = vm()
        model.onLocationChanged(41.0256, 28.9742)
        assertEquals(PlaceLookup.Found("Galata Kulesi, Beyoğlu, İstanbul"), model.placeLookup.value)
        assertEquals(listOf(41.0256 to 28.9742), places.calls)
    }

    @Test
    fun lookupInProgress_isLoading() {
        places.gate = CompletableDeferred()
        val model = vm()
        model.onLocationChanged(41.0, 29.0)
        assertEquals(PlaceLookup.Loading, model.placeLookup.value)
    }

    @Test
    fun noResult_isNotFound_andSameLocationCanRetry() {
        places.result = null
        val model = vm()
        model.onLocationChanged(41.0, 29.0)
        assertEquals(PlaceLookup.NotFound, model.placeLookup.value)
        places.result = "Beyoğlu, İstanbul"
        model.onLocationChanged(41.0, 29.0)   // aynı konum: bulunamadıysa tekrar denenir
        assertEquals(PlaceLookup.Found("Beyoğlu, İstanbul"), model.placeLookup.value)
        assertEquals(2, places.calls.size)
    }

    @Test
    fun noLocation_isIdleWithoutLookup() {
        val model = vm()
        model.onLocationChanged(0.0, 0.0)
        assertEquals(PlaceLookup.Idle, model.placeLookup.value)
        assertTrue(places.calls.isEmpty())
    }

    @Test
    fun newLocation_cancelsOlderLookup() {
        val gate = CompletableDeferred<Unit>()
        places.gate = gate
        val model = vm()
        model.onLocationChanged(1.0, 1.0)      // askıda kalır
        places.gate = null
        places.result = "Kadıköy, İstanbul"
        model.onLocationChanged(40.99, 29.03)  // eskiyi iptal eder
        gate.complete(Unit)
        assertEquals(PlaceLookup.Found("Kadıköy, İstanbul"), model.placeLookup.value)
    }

    @Test
    fun sameFoundLocationTwice_looksUpOnce() {
        val model = vm()
        model.onLocationChanged(41.0, 29.0)
        model.onLocationChanged(41.0, 29.0)
        assertEquals(1, places.calls.size)
    }

    @Test
    fun saveNote_secondCallIgnored() {
        val v = vm()
        assertTrue(v.saveNote("Başlık", "a"))
        assertFalse(v.saveNote("Başlık", "a"))
        assertEquals(1, repo.inserted.size)
    }

    @Test
    fun syncNotes_throttledWithin60s() {
        var now = 1_000_000L
        NoteViewModel.clock = { now }
        NoteViewModel.lastSyncStartMs = -1L
        try {
            val v = vm()
            v.syncNotes()
            now += 30_000
            v.syncNotes()
            assertEquals(1, repo.syncCalls)
            now += 31_000
            v.syncNotes()
            assertEquals(2, repo.syncCalls)
        } finally {
            NoteViewModel.clock = { System.currentTimeMillis() }
            NoteViewModel.lastSyncStartMs = -1L
        }
    }

    @Test
    fun hasUnsavedChanges_comparesTrimmedBothSides() {
        repo.notesById["n1"] = NoteEntity(id = "n1", title = " Eski ", description = " d ", latitude = 1.0, longitude = 2.0)
        val v = vm("n1")
        assertFalse(v.hasUnsavedChanges("Eski", "d", false, 1.0, 2.0))
    }

    // --- Kapak fotoğrafı ---
    private fun existingWithPhoto(isPublic: Boolean = false): NoteEntity {
        val n = NoteEntity(id = "n1", title = "Galata", description = "", latitude = 1.0, longitude = 2.0,
            ownerId = "u1", thumb = "TH", photoVersion = 1, isPublic = isPublic)
        repo.notesById["n1"] = n
        return n
    }

    private fun NoteViewModel.unsaved() = hasUnsavedChanges("Galata", "", false, 1.0, 2.0)

    @Test
    fun photo_pickOnExisting_isUnsavedAndSaved() {
        existingWithPhoto()
        val v = vm("n1")
        assertFalse(v.unsaved())
        v.pickPhoto("content://a")
        assertTrue(v.unsaved())
        assertTrue(v.photo.value is PhotoState.Shown)
        v.saveNote("Galata", "", 1.0, 2.0)
        val change = repo.photoChanges.single() as PhotoChange.Replace
        assertEquals("THUMB", change.thumb)
    }

    @Test
    fun photo_remove_isUnsavedAndSaved() {
        existingWithPhoto()
        val v = vm("n1")
        v.removePhoto()
        assertEquals(PhotoState.Empty, v.photo.value)
        assertTrue(v.unsaved())
        v.saveNote("Galata", "", 1.0, 2.0)
        assertEquals(PhotoChange.Remove, repo.photoChanges.single())
    }

    @Test
    fun photo_pickThenRemoveOnNewNote_isNoChange() {
        val v = vm()
        v.pickPhoto("content://a")
        assertTrue(v.hasUnsavedChanges("", "", false, 0.0, 0.0))
        v.removePhoto()
        assertFalse(v.hasUnsavedChanges("", "", false, 0.0, 0.0))
    }

    @Test
    fun photo_unreadable_keepsPreviousAndReports() = runTest(UnconfinedTestDispatcher()) {
        encoder.cover = null
        val v = vm()
        var error: String? = null
        val job = launch { error = v.saveError.first() }
        v.pickPhoto("content://bad")
        job.join()
        assertEquals(PhotoState.Empty, v.photo.value)
        assertEquals(NoteViewModel.PHOTO_UNREADABLE, error)
        assertFalse(v.hasUnsavedChanges("", "", false, 0.0, 0.0))
    }

    @Test
    fun photo_whileEncoding_saveIsRejected() {
        encoder.coverGate = CompletableDeferred()
        val v = vm()
        v.pickPhoto("content://a")
        assertEquals(PhotoState.Loading, v.photo.value)
        assertFalse(v.saveNote("b", "a", 1.0, 2.0))
        assertTrue(repo.inserted.isEmpty())
    }

    @Test
    fun photo_existingLoadsFullImage() {
        existingWithPhoto()
        repo.cover = byteArrayOf(5)
        val state = vm("n1").photo.value as PhotoState.Shown
        assertEquals(5.toByte(), state.full!![0])
    }

    @Test
    fun share_onlyWhenSavedNoteIsPublic() {
        existingWithPhoto(isPublic = false)
        assertFalse(vm("n1").canShare.value)
        existingWithPhoto(isPublic = true)
        assertTrue(vm("n1").canShare.value)
        assertFalse(vm().canShare.value)
    }
}
