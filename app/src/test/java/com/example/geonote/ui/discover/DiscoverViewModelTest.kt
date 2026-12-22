package com.example.geonote.ui.discover

import com.example.geonote.MainDispatcherRule
import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.repository.DiscoverError
import com.example.geonote.data.repository.SortMode
import com.example.geonote.testing.FakeDiscoverRepository
import com.example.geonote.testing.FakePlaceNameRepository
import com.example.geonote.data.repository.PlaceSearchResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import com.example.geonote.data.repository.DiscoverRepository
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class DiscoverViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private lateinit var repo: FakeDiscoverRepository
    private lateinit var places: FakePlaceNameRepository
    private lateinit var viewModel: DiscoverViewModel

    private fun note(id: String, lat: Double, helpful: Long) = PublicNote(
        id = id, title = id, description = "", latitude = lat, longitude = 29.0,
        timestamp = 0L, ownerId = "u", ownerName = "Ayşe", helpfulCount = helpful
    )

    @Before
    fun setUp() {
        repo = FakeDiscoverRepository()
        places = FakePlaceNameRepository()
        viewModel = DiscoverViewModel(repo, places, mapSettings, blocks)
    }

    private val mapSettings = com.example.geonote.testing.FakeMapSettingsRepository()

    private val blocks = com.example.geonote.testing.FakeBlockRepository()

    @Test
    fun blockedUsersNotes_areHidden_andComeBackWhenUnblocked() = runTest {
        repo.areaResult = Result.success(listOf(note("a", 41.0, 1), note("b", 41.0, 1).copy(ownerId = "kötü")))
        blocks.block("kötü", "K")
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        assertEquals(listOf("a"), (viewModel.state.value as DiscoverState.Loaded).notes.map { it.id })
        blocks.unblock("kötü")
        assertEquals(2, (viewModel.state.value as DiscoverState.Loaded).notes.size)
        assertEquals(1, repo.areaCalls)
        blocks.block("kötü", "K")
        blocks.block("u", "Ayşe")
        assertTrue(viewModel.state.value is DiscoverState.Empty)
    }

    @Test
    fun refreshOnReturn_reloadsQuietly_afterThrottle_andKeepsListOnError() = runTest {
        var now = 0L
        viewModel.clock = { now }
        viewModel.refreshOnReturn() // henüz alan yok
        assertEquals(0, repo.areaCalls)
        repo.areaResult = Result.success(listOf(note("a", 41.0, 1)))
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        viewModel.refreshOnReturn()
        assertEquals(1, repo.areaCalls)
        now = 31_000
        repo.areaResult = Result.success(listOf(note("a", 41.0, 1), note("b", 41.0, 1)))
        viewModel.refreshOnReturn()
        assertEquals(2, (viewModel.state.value as DiscoverState.Loaded).notes.size)
        now = 70_000
        repo.areaResult = Result.failure(DiscoverError.Offline)
        viewModel.refreshOnReturn()
        assertEquals(2, (viewModel.state.value as DiscoverState.Loaded).notes.size)
    }

    @Test
    fun mapType_defaultsNormal_andTogglePersists() {
        assertEquals(com.example.geonote.data.repository.MapType.NORMAL, viewModel.mapType.value)
        viewModel.toggleMapType()
        assertEquals(com.example.geonote.data.repository.MapType.HYBRID, viewModel.mapType.value)
        assertEquals(listOf(com.example.geonote.data.repository.MapType.HYBRID), mapSettings.saved)
    }

    @Test
    fun area_loaded_sortedNearestByDefault() {
        // Merkez 41.0; "yakin" en yakın, "uzak" en uzak
        repo.areaResult = Result.success(listOf(note("uzak", 41.3, 9), note("yakin", 41.01, 1)))
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        val state = viewModel.state.value as DiscoverState.Loaded
        assertEquals(SortMode.NEAREST, state.mode)
        assertEquals(listOf("yakin", "uzak"), state.notes.map { it.id })
    }

    @Test
    fun area_emptyResult_emitsEmpty() {
        repo.areaResult = Result.success(emptyList())
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        assertEquals(DiscoverState.Empty, viewModel.state.value)
    }

    @Test
    fun retry_afterAreaError_reloadsLastArea() {
        repo.areaResult = Result.failure(DiscoverError.Offline)
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        assertTrue(viewModel.state.value is DiscoverState.Error)
        repo.areaResult = Result.success(listOf(note("a", 41.01, 1)))
        viewModel.retry()
        assertTrue(viewModel.state.value is DiscoverState.Loaded)
    }

    @Test
    fun retry_withoutPreviousArea_isNoOp() {
        viewModel.retry()
        assertEquals(DiscoverState.Idle, viewModel.state.value)
    }

    @Test
    fun areaError_showsOfflineMessage() {
        repo.areaResult = Result.failure(RuntimeException("x"))
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        assertEquals(DiscoverState.Error("Keşfet için internet gerekiyor."), viewModel.state.value)
    }

    @Test
    fun offlineError_showsOfflineMessage() {
        repo.areaResult = Result.failure(DiscoverError.Offline)
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        assertEquals(DiscoverState.Error("Keşfet için internet gerekiyor."), viewModel.state.value)
    }

    @Test
    fun notReadyError_showsPreparingMessage() {
        repo.areaResult = Result.failure(DiscoverError.NotReady)
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        assertEquals(
            DiscoverState.Error("Keşfet şu an hazırlanıyor, biraz sonra tekrar dene."),
            viewModel.state.value
        )
    }

    @Test
    fun cameraSettled_isExposed() {
        assertEquals(null, viewModel.lastCamera)
        viewModel.onCameraSettled(41.5, 29.5, 13f)
        assertEquals(DiscoverViewModel.Camera(41.5, 29.5, 13f), viewModel.lastCamera)
    }

    @Test
    fun setSortMode_resortsWithoutRefetch() {
        repo.areaResult = Result.success(listOf(note("yakin", 41.01, 1), note("uzak", 41.3, 9)))
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        viewModel.setSortMode(SortMode.MOST_HELPFUL)
        val state = viewModel.state.value as DiscoverState.Loaded
        assertEquals(listOf("uzak", "yakin"), state.notes.map { it.id })
        assertEquals(1, repo.areaCalls)
    }

    @Test
    fun smallCameraMove_doesNotRefetch() {
        repo.areaResult = Result.success(listOf(note("a", 41.01, 1)))
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        // ~111 m kayma, yarıçap %2 değişti: tekrar istek yok
        viewModel.onAreaChanged(41.001, 29.0, 5100.0)
        assertEquals(1, repo.areaCalls)
        assertTrue(viewModel.state.value is DiscoverState.Loaded)
        // Büyük kayma: yeni istek
        viewModel.onAreaChanged(41.5, 29.0, 5000.0)
        assertEquals(2, repo.areaCalls)
    }

    @Test
    fun newRequest_cancelsPreviousInFlight() {
        val gate = CompletableDeferred<Result<List<PublicNote>>>()
        var call = 0
        val slowRepo = object : DiscoverRepository by repo {
            override suspend fun notesInArea(centerLat: Double, centerLng: Double, radiusMeters: Double): Result<List<PublicNote>> =
                if (call++ == 0) gate.await() else Result.success(listOf(note("ikinci", 41.5, 1)))
        }
        val vm = DiscoverViewModel(slowRepo, places, mapSettings, blocks)
        vm.onAreaChanged(41.0, 29.0, 5000.0)
        vm.onAreaChanged(41.5, 29.0, 5000.0)
        // Birinci istek iptal edildi; tamamlansa bile yayınlanmamalı
        gate.complete(Result.success(listOf(note("birinci", 41.0, 1))))
        val state = vm.state.value as DiscoverState.Loaded
        assertEquals(listOf("ikinci"), state.notes.map { it.id })
    }

    @Test
    fun retryAfterError_refetchesSameArea() {
        repo.areaResult = Result.failure(RuntimeException("x"))
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        repo.areaResult = Result.success(listOf(note("a", 41.01, 1)))
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        assertEquals(2, repo.areaCalls)
        assertTrue(viewModel.state.value is DiscoverState.Loaded)
    }

    @Test
    fun loaded_exposesDistancesFromCenter() {
        repo.areaResult = Result.success(listOf(note("a", 41.01, 1)))
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        val state = viewModel.state.value as DiscoverState.Loaded
        val d = state.distances.getValue("a")
        assertTrue(d in 1000.0..1200.0)
    }

    @Test
    fun imeSearch_selectsFirstResult() = runTest {
        val goreme = PlaceSearchResult("Göreme, Nevşehir", 38.6431, 34.8289)
        places.searchResults = listOf(goreme)
        viewModel.search("  Kapadokya ")
        val target = viewModel.moveCamera.first()
        assertEquals(CameraTarget(38.6431, 34.8289, 15f, "Göreme, Nevşehir"), target)
        assertEquals(goreme, viewModel.selectedPlace.value)
        assertEquals(listOf("Kapadokya"), places.listSearches)
        assertFalse(viewModel.searching.value)
    }

    @Test
    fun search_notFound_emitsMessage() = runTest {
        places.searchResults = emptyList()
        val messages = mutableListOf<String>()
        val job = launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) {
            viewModel.message.toList(messages)
        }
        viewModel.search("Zzzzz")
        assertEquals(listOf("\"Zzzzz\" bulunamadı."), messages)
        job.cancel()
    }

    @Test
    fun search_tooShort_doesNotCallRepository() = runTest {
        val messages = mutableListOf<String>()
        val job = launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) {
            viewModel.message.toList(messages)
        }
        viewModel.search(" a ")
        assertEquals(listOf("En az 2 harf yaz."), messages)
        assertTrue(places.listSearches.isEmpty())
        job.cancel()
    }

    @Test
    fun search_setsSearchingWhileRunning() {
        val gate = CompletableDeferred<Unit>()
        val slow = object : com.example.geonote.data.repository.PlaceNameRepository by places {
            override suspend fun searchPlaces(query: String, max: Int): List<PlaceSearchResult> {
                gate.await()
                return places.searchResults
            }
        }
        val vm = DiscoverViewModel(repo, slow, mapSettings, blocks)
        vm.search("Kapadokya")
        assertTrue(vm.searching.value)
        gate.complete(Unit)
        assertFalse(vm.searching.value)
    }

    private val anitkabir = PlaceSearchResult("Anıtkabir, Çankaya, Ankara", 39.925, 32.8369)

    @Test
    fun onQueryChanged_debouncesAndPublishesSuggestions() = runTest {
        places.searchResults = listOf(anitkabir)
        viewModel.onQueryChanged("Anı")
        viewModel.onQueryChanged("Anıtkabir")
        mainRule.testDispatcher.scheduler.advanceTimeBy(299)
        assertTrue(viewModel.suggestions.value.isEmpty())
        assertTrue(places.listSearches.isEmpty())
        mainRule.testDispatcher.scheduler.advanceTimeBy(2)
        mainRule.testDispatcher.scheduler.runCurrent()
        assertEquals(listOf(anitkabir), viewModel.suggestions.value)
        assertEquals(listOf("Anıtkabir"), places.listSearches)
    }

    @Test
    fun shortQuery_clearsSuggestions() = runTest {
        places.searchResults = listOf(anitkabir)
        viewModel.onQueryChanged("Anıtkabir")
        mainRule.testDispatcher.scheduler.advanceTimeBy(500)
        mainRule.testDispatcher.scheduler.runCurrent()
        assertEquals(1, viewModel.suggestions.value.size)
        viewModel.onQueryChanged("A")
        assertTrue(viewModel.suggestions.value.isEmpty())
    }

    @Test
    fun selectPlace_setsSelectedAndEmitsCamera_andClearsSuggestions() = runTest {
        places.searchResults = listOf(anitkabir)
        viewModel.onQueryChanged("Anıtkabir")
        mainRule.testDispatcher.scheduler.advanceTimeBy(500)
        mainRule.testDispatcher.scheduler.runCurrent()
        viewModel.selectPlace(anitkabir)
        assertEquals(anitkabir, viewModel.selectedPlace.value)
        assertTrue(viewModel.suggestions.value.isEmpty())
        assertEquals(CameraTarget(39.925, 32.8369, 15f, "Anıtkabir, Çankaya, Ankara"), viewModel.moveCamera.first())
        // Seçimden sonra kutuya yazılan ad yeniden öneri aramasın
        viewModel.onQueryChanged(anitkabir.name)
        mainRule.testDispatcher.scheduler.advanceTimeBy(500)
        mainRule.testDispatcher.scheduler.runCurrent()
        assertTrue(viewModel.suggestions.value.isEmpty())
    }

    @Test
    fun clearSearch_clearsSelectedPlace() {
        viewModel.selectPlace(anitkabir)
        viewModel.clearSearch()
        assertEquals(null, viewModel.selectedPlace.value)
        assertTrue(viewModel.suggestions.value.isEmpty())
    }

    @Test
    fun suggestionsLoading_trueWhileQuerying_thenFalse() = runTest {
        places.searchResults = listOf(anitkabir)
        viewModel.onQueryChanged("Anıtkabir")
        assertTrue(viewModel.suggestionsLoading.value)
        mainRule.testDispatcher.scheduler.advanceTimeBy(350)
        mainRule.testDispatcher.scheduler.runCurrent()
        assertFalse(viewModel.suggestionsLoading.value)
        assertFalse(viewModel.noResults.value)
    }

    @Test
    fun emptyResult_setsNoResults_andNewQueryClearsIt() = runTest {
        places.searchResults = emptyList()
        viewModel.onQueryChanged("zzzzz")
        mainRule.testDispatcher.scheduler.advanceTimeBy(350)
        mainRule.testDispatcher.scheduler.runCurrent()
        assertTrue(viewModel.noResults.value)
        viewModel.onQueryChanged("zzzzzy")
        assertFalse(viewModel.noResults.value)
    }

    @Test
    fun newQuery_keepsPreviousSuggestionsWhileLoading() = runTest {
        places.searchResults = listOf(anitkabir)
        viewModel.onQueryChanged("Anıtkabir")
        mainRule.testDispatcher.scheduler.advanceTimeBy(350)
        mainRule.testDispatcher.scheduler.runCurrent()
        viewModel.onQueryChanged("Anıtkabir M")
        assertEquals(listOf(anitkabir), viewModel.suggestions.value)
        assertTrue(viewModel.suggestionsLoading.value)
    }

    @Test
    fun selectPlace_requestsAreaNotesImmediately() = runTest {
        viewModel.selectPlace(anitkabir)
        assertEquals(1, repo.areaCalls)
    }

    @Test
    fun usersWhoBlockedMe_andBannedText_areHidden() = runTest {
        repo.areaResult = Result.success(listOf(
            note("a", 41.0, 1), note("b", 41.0, 1).copy(ownerId = "beniEngelleyen"),
            note("c", 41.0, 1).copy(description = "siktir")))
        blocks.blockedBy.value = setOf("beniEngelleyen")
        viewModel.onAreaChanged(41.0, 29.0, 5000.0)
        assertEquals(listOf("a"), (viewModel.state.value as DiscoverState.Loaded).notes.map { it.id })
    }
}
