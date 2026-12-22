package com.example.geonote.ui.discover

import androidx.lifecycle.SavedStateHandle
import com.example.geonote.MainDispatcherRule
import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.repository.DiscoverError
import com.example.geonote.testing.FakeAuthRepository
import com.example.geonote.testing.FakeDiscoverRepository
import com.example.geonote.testing.FakePlaceNameRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PublicNoteViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private lateinit var discover: FakeDiscoverRepository
    private lateinit var auth: FakeAuthRepository
    private lateinit var places: FakePlaceNameRepository

    private val note = PublicNote("n1", "Başlık", "Açıklama", 41.0, 29.0, 1L, "owner1", "Ayşe", 5L)

    @Before
    fun setUp() {
        discover = FakeDiscoverRepository().apply { noteResult = Result.success(note) }
        places = FakePlaceNameRepository("Galata, Beyoğlu, İstanbul")
        auth = FakeAuthRepository().apply {
            currentUserId = "me"
            isEmailVerified = true
        }
    }

    private val blocks = com.example.geonote.testing.FakeBlockRepository()

    private fun vm() = PublicNoteViewModel(discover, auth, places, blocks, SavedStateHandle(mapOf("noteId" to "n1")))

    private fun PublicNoteViewModel.loaded() = state.value as PublicNoteState.Loaded

    @Test
    fun blockAuthor_blocksAndCloses_evenWhenUnverified() = runTest(UnconfinedTestDispatcher()) {
        auth.isEmailVerified = false
        val viewModel = vm()
        val closed = mutableListOf<String>()
        val job = launch { viewModel.authorBlocked.collect { closed.add(it) } }
        viewModel.blockAuthor()
        assertEquals("owner1", blocks.blocked.value.single().uid)
        assertEquals(listOf("Ayşe"), closed)
        job.cancel()
    }

    @Test
    fun blockAuthor_failure_staysOpenWithMessage() = runTest(UnconfinedTestDispatcher()) {
        blocks.fail = true
        val viewModel = vm()
        val messages = mutableListOf<String>()
        val closed = mutableListOf<String>()
        val jobs = listOf(launch { viewModel.message.collect { messages.add(it) } },
            launch { viewModel.authorBlocked.collect { closed.add(it) } })
        viewModel.blockAuthor()
        assertEquals(1, messages.size)
        assertTrue(closed.isEmpty())
        jobs.forEach { it.cancel() }
    }

    @Test
    fun blockAuthor_ownNote_ignored() {
        auth.currentUserId = "owner1"
        vm().blockAuthor()
        assertTrue(blocks.blocked.value.isEmpty())
    }

    @Test
    fun locationLabel_showsPlaceName() {
        val viewModel = vm()
        assertEquals("📍 Galata, Beyoğlu, İstanbul", viewModel.locationLabel.value)
        assertEquals(listOf(41.0 to 29.0), places.calls)
    }

    @Test
    fun locationLabel_whileResolving_showsFinding() {
        places.gate = CompletableDeferred()
        val viewModel = vm()
        assertEquals("📍 Konum bulunuyor…", viewModel.locationLabel.value)
        places.gate!!.complete(Unit)
        assertEquals("📍 Galata, Beyoğlu, İstanbul", viewModel.locationLabel.value)
    }

    @Test
    fun locationLabel_whenLookupFails_fallsBackToCoordinates() {
        places.result = null
        assertEquals("📍 41.00000, 29.00000", vm().locationLabel.value)
    }

    @Test
    fun ownNote_cannotInteract() {
        auth.currentUserId = "owner1"
        val s = vm().loaded()
        assertTrue(s.isMine)
        assertFalse(s.canInteract)
    }

    @Test
    fun unverified_cannotInteract_andShowsMessageOnTap() = runTest(UnconfinedTestDispatcher()) {
        auth.isEmailVerified = false
        val viewModel = vm()
        assertFalse(viewModel.loaded().canInteract)
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.toggleHelpful()
        assertEquals(listOf("Bunun için önce e-postanı doğrula (Profil sekmesi)."), msgs)
        assertTrue(discover.setHelpfulCalls.isEmpty())
        job.cancel()
    }

    @Test
    fun toggleHelpful_optimisticIncrement() {
        val viewModel = vm()
        viewModel.toggleHelpful()
        val s = viewModel.loaded()
        assertTrue(s.helpfulByMe)
        assertEquals(6L, s.note.helpfulCount)
        assertEquals(listOf(true), discover.setHelpfulCalls)
    }

    @Test
    fun toggleHelpful_failure_rollsBack() = runTest(UnconfinedTestDispatcher()) {
        discover.setHelpfulResult = Result.failure(Exception("Hata oldu"))
        val viewModel = vm()
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.toggleHelpful()
        val s = viewModel.loaded()
        assertFalse(s.helpfulByMe)
        assertEquals(5L, s.note.helpfulCount)
        assertEquals(listOf("İşlem tamamlanamadı, tekrar dene."), msgs)
        job.cancel()
    }

    @Test
    fun toggleHelpful_ignoresTapWhileInFlight() {
        val gate = CompletableDeferred<Unit>()
        discover.setHelpfulGate = gate
        val viewModel = vm()
        viewModel.toggleHelpful()
        viewModel.toggleHelpful()
        assertEquals(1, discover.setHelpfulCalls.size)
        assertEquals(6L, viewModel.loaded().note.helpfulCount)
        gate.complete(Unit)
        viewModel.toggleHelpful()
        assertEquals(listOf(true, false), discover.setHelpfulCalls)
        assertEquals(5L, viewModel.loaded().note.helpfulCount)
    }

    @Test
    fun toggleUnhelpful_optimisticIncrement() {
        val viewModel = vm()
        viewModel.toggleUnhelpful()
        val s = viewModel.loaded()
        assertTrue(s.unhelpfulByMe)
        assertFalse(s.helpfulByMe)
        assertEquals(1L, s.note.unhelpfulCount)
        assertEquals(listOf(true), discover.setUnhelpfulCalls)
    }

    @Test
    fun toggleUnhelpful_failure_rollsBack() = runTest(UnconfinedTestDispatcher()) {
        discover.setUnhelpfulResult = Result.failure(Exception("Hata"))
        val viewModel = vm()
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.toggleUnhelpful()
        val s = viewModel.loaded()
        assertFalse(s.unhelpfulByMe)
        assertEquals(0L, s.note.unhelpfulCount)
        assertEquals(listOf("İşlem tamamlanamadı, tekrar dene."), msgs)
        job.cancel()
    }

    @Test
    fun switchHelpfulToUnhelpful_removesHelpfulFirst_thenAddsUnhelpful() {
        discover.helpfulByMe = true
        val viewModel = vm()
        viewModel.toggleUnhelpful()
        assertEquals(listOf("helpful:false", "unhelpful:true"), discover.voteCalls)
        val s = viewModel.loaded()
        assertFalse(s.helpfulByMe)
        assertTrue(s.unhelpfulByMe)
        assertEquals(4L, s.note.helpfulCount)
        assertEquals(1L, s.note.unhelpfulCount)
    }

    @Test
    fun switchUnhelpfulToHelpful_removesUnhelpfulFirst_thenAddsHelpful() {
        discover.unhelpfulByMe = true
        discover.noteResult = Result.success(note.copy(unhelpfulCount = 2L))
        val viewModel = vm()
        viewModel.toggleHelpful()
        assertEquals(listOf("unhelpful:false", "helpful:true"), discover.voteCalls)
        val s = viewModel.loaded()
        assertTrue(s.helpfulByMe)
        assertFalse(s.unhelpfulByMe)
        assertEquals(6L, s.note.helpfulCount)
        assertEquals(1L, s.note.unhelpfulCount)
    }

    @Test
    fun switch_secondStepFails_fullRollback() = runTest(UnconfinedTestDispatcher()) {
        discover.helpfulByMe = true
        discover.setUnhelpfulResult = Result.failure(Exception("Hata"))
        val viewModel = vm()
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.toggleUnhelpful()
        val s = viewModel.loaded()
        assertTrue(s.helpfulByMe)
        assertFalse(s.unhelpfulByMe)
        assertEquals(5L, s.note.helpfulCount)
        assertEquals(0L, s.note.unhelpfulCount)
        assertEquals(listOf("İşlem tamamlanamadı, tekrar dene."), msgs)
        // Sunucuda kaldırılan faydalı oyu geri koymayı dener
        assertEquals(listOf("helpful:false", "unhelpful:true", "helpful:true"), discover.voteCalls)
        job.cancel()
    }

    @Test
    fun switch_restoreAlsoFails_reloadsServerState() = runTest(UnconfinedTestDispatcher()) {
        discover.helpfulByMe = true
        discover.setUnhelpfulResult = Result.failure(Exception("Hata"))
        // Eski oyu geri koyma (helpful:true) da düşer; helpful:false başarılı
        discover.setHelpfulResultFor = { on -> if (on) Result.failure(Exception("Hata")) else Result.success(Unit) }
        val viewModel = vm()
        val job = launch { viewModel.message.collect { } }
        // Sunucudaki gerçek durum: oy kalkmış, sayaç 4
        discover.noteResult = Result.success(note.copy(helpfulCount = 4L))
        discover.myVoteOverride = Result.success(com.example.geonote.data.repository.Vote.NONE)
        viewModel.toggleUnhelpful()
        val s = viewModel.loaded()
        assertFalse(s.helpfulByMe)
        assertFalse(s.unhelpfulByMe)
        assertEquals(4L, s.note.helpfulCount)
        job.cancel()
    }

    @Test
    fun switch_restoreFails_andReloadFails_keepsPreviousState() = runTest(UnconfinedTestDispatcher()) {
        discover.helpfulByMe = true
        discover.setUnhelpfulResult = Result.failure(Exception("Hata"))
        discover.setHelpfulResultFor = { on -> if (on) Result.failure(Exception("Hata")) else Result.success(Unit) }
        val viewModel = vm()
        val job = launch { viewModel.message.collect { } }
        discover.myVoteOverride = Result.failure(Exception("ağ"))
        viewModel.toggleUnhelpful()
        val s = viewModel.loaded()
        assertTrue(s.helpfulByMe)
        assertFalse(s.unhelpfulByMe)
        assertEquals(5L, s.note.helpfulCount)
        job.cancel()
    }

    @Test
    fun myVoteFailure_onLoad_showsNoteReadOnlyOffline() {
        discover.myVoteOverride = Result.failure(Exception("ağ"))
        val s = vm().state.value as PublicNoteState.Loaded
        assertTrue(s.offline)
        assertFalse(s.canInteract)
        assertFalse(s.helpfulByMe)
    }

    @Test
    fun offline_voteTap_showsOfflineMessageNotVerifyMessage() = runTest(UnconfinedTestDispatcher()) {
        discover.myVoteOverride = Result.failure(Exception("ağ"))
        val viewModel = vm()
        val messages = mutableListOf<String>()
        val job = launch { viewModel.message.collect { messages.add(it) } }
        viewModel.toggleHelpful()
        assertEquals(listOf("Çevrimdışısın; oy verilemez."), messages)
        assertTrue(discover.voteCalls.isEmpty())
        job.cancel()
    }

    @Test
    fun noteMissingEverywhere_stillShowsError() {
        discover.noteResult = Result.failure(Exception("Anı yüklenemedi. İnternet bağlantını kontrol et."))
        assertTrue(vm().state.value is PublicNoteState.Error)
    }

    @Test
    fun report_alreadyReported_showsMessage() = runTest(UnconfinedTestDispatcher()) {
        discover.reportResult = Result.failure(DiscoverError.AlreadyReported)
        val viewModel = vm()
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.report("Spam")
        assertEquals(listOf("Bu anıyı zaten bildirdin."), msgs)
        job.cancel()
    }

    @Test
    fun unhelpful_ownNote_isIgnored() {
        auth.currentUserId = "owner1"
        val viewModel = vm()
        viewModel.toggleUnhelpful()
        assertTrue(discover.setUnhelpfulCalls.isEmpty())
        assertEquals(0L, viewModel.loaded().note.unhelpfulCount)
    }

    @Test
    fun unhelpful_unverified_showsMessage() = runTest(UnconfinedTestDispatcher()) {
        auth.isEmailVerified = false
        val viewModel = vm()
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.toggleUnhelpful()
        assertEquals(listOf("Bunun için önce e-postanı doğrula (Profil sekmesi)."), msgs)
        assertTrue(discover.setUnhelpfulCalls.isEmpty())
        job.cancel()
    }

    @Test
    fun unhelpful_ignoresTapWhileInFlight() {
        val gate = CompletableDeferred<Unit>()
        discover.setUnhelpfulGate = gate
        val viewModel = vm()
        viewModel.toggleUnhelpful()
        viewModel.toggleUnhelpful()
        viewModel.toggleHelpful()
        assertEquals(listOf("unhelpful:true"), discover.voteCalls)
        assertEquals(1L, viewModel.loaded().note.unhelpfulCount)
        gate.complete(Unit)
    }

    @Test
    fun report_success_showsThanks() = runTest(UnconfinedTestDispatcher()) {
        val viewModel = vm()
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.report("Spam")
        assertEquals(listOf("Spam"), discover.reportedReasons)
        assertEquals(listOf("Şikâyetin alındı, teşekkürler."), msgs)
        job.cancel()
    }

    @Test
    fun report_failure_showsTurkishMessage() = runTest(UnconfinedTestDispatcher()) {
        discover.reportResult = Result.failure(Exception("PERMISSION_DENIED: Missing permissions"))
        val viewModel = vm()
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.report("Spam")
        assertEquals(listOf("Şikâyet gönderilemedi, tekrar dene."), msgs)
        job.cancel()
    }

    @Test
    fun report_ignoredWhileInFlight() {
        val gate = CompletableDeferred<Unit>()
        discover.reportGate = gate
        val viewModel = vm()
        viewModel.report("Spam")
        viewModel.report("Spam")
        assertEquals(1, discover.reportedReasons.size)
        gate.complete(Unit)
        viewModel.report("Diğer")
        assertEquals(listOf("Spam", "Diğer"), discover.reportedReasons)
    }

    @Test
    fun loadFailure_showsError() {
        discover.noteResult = Result.failure(Exception("Bu anı artık mevcut değil."))
        val s = vm().state.value as PublicNoteState.Error
        assertEquals("Bu anı artık mevcut değil.", s.message)
    }

    // --- Çevrimdışı (yazma kuyruğa alındı) ---

    @Test
    fun toggleHelpful_queued_keepsOptimisticState_andFreesTap() = runTest(UnconfinedTestDispatcher()) {
        discover.setHelpfulResult = Result.failure(DiscoverError.Queued)
        val viewModel = vm()
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.toggleHelpful()
        val s = viewModel.loaded()
        assertTrue(s.helpfulByMe)
        assertEquals(6L, s.note.helpfulCount)
        assertEquals(listOf("Bağlantı yok; bağlanınca gönderilecek."), msgs)
        // voteInFlight temizlendi: geri alma dokunuşu kabul edilir
        viewModel.toggleHelpful()
        assertEquals(listOf(true, false), discover.setHelpfulCalls)
        job.cancel()
    }

    @Test
    fun report_queued_showsOfflineMessage_andFreesTap() = runTest(UnconfinedTestDispatcher()) {
        discover.reportResult = Result.failure(DiscoverError.Queued)
        val viewModel = vm()
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.report("Spam")
        assertEquals(listOf("Bağlantı yok; bağlanınca gönderilecek."), msgs)
        viewModel.report("Diğer")
        assertEquals(listOf("Spam", "Diğer"), discover.reportedReasons)
        job.cancel()
    }

    @Test
    fun photo_loadedWhenNoteHasThumb() {
        discover.noteResult = Result.success(note.copy(thumb = "TH"))
        discover.coverResult = byteArrayOf(3)
        assertEquals(3.toByte(), vm().photo.value!![0])
    }

    @Test
    fun photo_deniedOrMissing_staysHidden() {
        discover.noteResult = Result.success(note.copy(thumb = "TH"))
        assertEquals(null, vm().photo.value)
    }

    @Test
    fun photo_withoutThumb_isNotRequested() {
        vm()
        assertEquals(0, discover.coverCalls)
    }

    @Test
    fun share_publicNote_usesPlaceNameNeverCoordinates() = runTest(UnconfinedTestDispatcher()) {
        places.result = null
        val request = vm().shareRequest()!!
        assertEquals(null, request.place)
        assertEquals("Ayşe", request.author)
    }

    @Test
    fun share_privateNote_isRefused() = runTest(UnconfinedTestDispatcher()) {
        discover.noteResult = Result.success(note.copy(isPublic = false))
        assertEquals(null, vm().shareRequest())
    }

    @Test
    fun reportAuthor_reportsTheOwner() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm()
        val owner = (vm.state.value as PublicNoteState.Loaded).note.ownerId
        vm.reportAuthor("Spam")
        assertEquals(listOf(owner to "Spam"), discover.userReports)
    }
}
