package com.example.geonote.ui.profile

import com.example.geonote.MainDispatcherRule
import com.example.geonote.data.model.NoteEntity
import com.example.geonote.data.model.ProfileDetails
import com.example.geonote.data.model.SocialLinks
import com.example.geonote.data.model.UserProfile
import com.example.geonote.data.model.PublicNote
import com.example.geonote.testing.FakeAuthRepository
import com.example.geonote.testing.FakeDiscoverRepository
import com.example.geonote.testing.FakeGeoNoteRepository
import com.example.geonote.testing.FakePhotoEncoder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private lateinit var auth: FakeAuthRepository
    private lateinit var notes: FakeGeoNoteRepository
    private lateinit var discover: FakeDiscoverRepository
    private lateinit var viewModel: ProfileViewModel
    private val photos = FakePhotoEncoder()
    private val blocks = com.example.geonote.testing.FakeBlockRepository()

    private val moderation = com.example.geonote.testing.FakeModerationRepository()

    @Before
    fun setUp() {
        auth = FakeAuthRepository().apply {
            currentUserId = "uid1"
            profile = UserProfile("uid1", "Ayşe", 1000L)
        }
        notes = FakeGeoNoteRepository()
        discover = FakeDiscoverRepository()
        viewModel = ProfileViewModel(auth, notes, discover, photos, blocks, moderation)
    }

    @Test
    fun ownProfile_showsVerificationState() {
        auth.isEmailVerified = true
        viewModel.load("")
        val state = viewModel.state.value as ProfileState.Loaded
        assertEquals("Ayşe", state.profile.displayName)
        assertTrue(state.isMe)
        assertTrue(state.isVerified)
    }

    @Test
    fun toggleBlock_onOtherProfile_blocksThenUnblocks() {
        auth.profile = UserProfile("uid2", "Mehmet", 5L)
        viewModel.load("uid2")
        viewModel.toggleBlock()
        assertTrue((viewModel.state.value as ProfileState.Loaded).isBlocked)
        assertEquals("uid2", blocks.blocked.value.single().uid)
        viewModel.load("uid2")
        assertTrue((viewModel.state.value as ProfileState.Loaded).isBlocked)
        viewModel.toggleBlock()
        assertFalse((viewModel.state.value as ProfileState.Loaded).isBlocked)
        assertTrue(blocks.blocked.value.isEmpty())
    }

    @Test
    fun toggleBlock_onOwnProfile_ignored() {
        viewModel.load("")
        viewModel.toggleBlock()
        assertTrue(blocks.blocked.value.isEmpty())
    }

    @Test
    fun otherProfile_isNotMe() {
        auth.profile = UserProfile("uid2", "Mehmet", 5L)
        viewModel.load("uid2")
        assertEquals(false, (viewModel.state.value as ProfileState.Loaded).isMe)
    }

    @Test
    fun missingProfile_showsError() {
        auth.profile = null
        viewModel.load("")
        assertTrue(viewModel.state.value is ProfileState.Error)
    }

    @Test
    fun requestSignOut_withUnsynced_emitsWarningCount() = runTest(UnconfinedTestDispatcher()) {
        notes.unsynced = 3
        val counts = mutableListOf<Int>()
        val job = launch { viewModel.signOutWarning.collect { counts.add(it) } }
        viewModel.requestSignOut()
        assertEquals(listOf(3), counts)
        assertEquals(0, notes.signOutCalls)
        job.cancel()
    }

    @Test
    fun requestSignOut_allSynced_stillAsksFirst() = runTest(UnconfinedTestDispatcher()) {
        notes.unsynced = 0
        val counts = mutableListOf<Int>()
        val job = launch { viewModel.signOutWarning.collect { counts.add(it) } }
        viewModel.requestSignOut()
        assertEquals(listOf(0), counts)
        assertEquals(0, notes.signOutCalls)
        job.cancel()
    }

    @Test
    fun signedOut_isNotLostWhenCollectedLate() = runTest(UnconfinedTestDispatcher()) {
        notes.unsynced = 0
        viewModel.confirmSignOut() // dinleyici yokken yayınlanır
        var signedOut = false
        val job = launch { viewModel.signedOut.collect { signedOut = true } }
        assertTrue(signedOut)
        job.cancel()
    }

    @Test
    fun confirmSignOut_signsOutAndEmitsSignedOut() = runTest(UnconfinedTestDispatcher()) {
        notes.unsynced = 2
        var signedOut = false
        val job = launch { viewModel.signedOut.collect { signedOut = true } }
        viewModel.confirmSignOut()
        assertEquals(1, notes.signOutCalls)
        assertTrue(signedOut)
        job.cancel()
    }

    @Test
    fun refreshVerification_updatesState() {
        viewModel.load("")
        auth.refreshResult = Result.success(true)
        viewModel.refreshVerification()
        assertTrue((viewModel.state.value as ProfileState.Loaded).isVerified)
    }

    @Test
    fun refreshVerification_stillUnverified_emitsMessage() = runTest(UnconfinedTestDispatcher()) {
        viewModel.load("")
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.refreshVerification()
        assertEquals(listOf("E-posta henüz doğrulanmamış görünüyor."), msgs)
        job.cancel()
    }

    @Test
    fun resendVerification_emitsMessage() = runTest(UnconfinedTestDispatcher()) {
        viewModel.load("")
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.resendVerification()
        assertEquals(listOf("Doğrulama e-postası gönderildi."), msgs)
        job.cancel()
    }

    @Test
    fun otherProfile_loadsPublicNotes_hidesAccountActions() {
        auth.isEmailVerified = true
        auth.profile = UserProfile("uid2", "Mehmet", 5L)
        val pn = PublicNote("n1", "T", "D", 1.0, 2.0, 3L, "uid2", "Mehmet", 0L)
        discover.userNotesResult = Result.success(listOf(pn))
        viewModel.load("uid2")
        val state = viewModel.state.value as ProfileState.Loaded
        assertFalse(state.isMe)
        assertFalse(state.isVerified)
        assertEquals(listOf(pn), state.publicNotes)
    }

    @Test
    fun publicNotesFailure_stillShowsProfile_withMessage() = runTest(UnconfinedTestDispatcher()) {
        discover.userNotesResult = Result.failure(Exception("x"))
        val msgs = mutableListOf<String>()
        val job = launch { viewModel.message.collect { msgs.add(it) } }
        viewModel.load("")
        val state = viewModel.state.value as ProfileState.Loaded
        assertTrue(state.publicNotes.isEmpty())
        assertEquals(listOf("Anılar yüklenemedi."), msgs)
        job.cancel()
    }

    // --- Kişisel bilgiler ve istatistikler ---

    private fun note(id: String, public: Boolean) =
        NoteEntity(id = id, title = id, description = "", latitude = 1.0, longitude = 1.0, isPublic = public)

    private fun pub(id: String, helpful: Long) =
        PublicNote(id, id, "", 1.0, 1.0, 0L, "uid1", "Ayşe", helpful)

    @Test
    fun ownProfile_showsStats() {
        notes.allNotes = listOf(note("a", false), note("b", true), note("c", true))
        discover.userNotesResult = Result.success(listOf(pub("b", 3), pub("c", 4)))
        viewModel.load("")
        val s = viewModel.state.value as ProfileState.Loaded
        assertEquals(3, s.stats.notes)
        assertEquals(2, s.stats.publicNotes)
        assertEquals(7L, s.stats.helpfulReceived)
    }

    @Test
    fun otherProfile_hidesPrivateNoteCount() {
        auth.profile = UserProfile("uid2", "Semra", 1L)
        discover.userNotesResult = Result.success(listOf(pub("x", 1)))
        viewModel.load("uid2")
        val s = viewModel.state.value as ProfileState.Loaded
        assertEquals(null, s.stats.notes)
        assertEquals(1, s.stats.publicNotes)
    }

    private fun TestScope.collectMessages(into: MutableList<String>) =
        launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.message.collect { into += it } }

    private fun TestScope.collectSaved(into: MutableList<Unit>) =
        launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.profileSaved.collect { into += it } }

    private fun save(
        bio: String = "", city: String = "", interests: List<String> = emptyList(),
        ig: String = "", x: String = "", tt: String = "", fb: String = "", public: Boolean = true
    ) = viewModel.saveProfile(bio, city, interests, ig, x, tt, fb, public)

    @Test
    fun saveProfile_valid_writesOnlyChangedDetails_singleCall() = runTest(UnconfinedTestDispatcher()) {
        viewModel.load("")
        val messages = mutableListOf<String>()
        val saved = mutableListOf<Unit>()
        val j1 = collectMessages(messages); val j2 = collectSaved(saved)
        assertTrue(save(bio = "Gezgin", city = "İzmir", interests = listOf("Deniz")))
        val u = auth.profileUpdates.single()
        assertEquals(ProfileDetails("Gezgin", "İzmir", listOf("Deniz"), ""), u.details)
        assertEquals(null, u.links)          // sosyal alanlar değişmedi
        assertEquals(null, u.socialsPublic)  // anahtar değişmedi
        assertEquals("İzmir", (viewModel.state.value as ProfileState.Loaded).profile.city)
        assertEquals(listOf("Profil güncellendi."), messages)
        assertEquals(1, saved.size)
        assertFalse(viewModel.profileSaving.value)
        j1.cancel(); j2.cancel()
    }

    @Test
    fun saveProfile_unchangedEverything_writesNothingButCloses() = runTest(UnconfinedTestDispatcher()) {
        viewModel.load("")
        val saved = mutableListOf<Unit>()
        val j = collectSaved(saved)
        assertTrue(save())
        assertTrue(auth.profileUpdates.isEmpty())
        assertEquals(1, saved.size)
        j.cancel()
    }

    @Test
    fun saveProfile_invalidDetails_skipsRepository_noSavedEvent() = runTest(UnconfinedTestDispatcher()) {
        viewModel.load("")
        val messages = mutableListOf<String>()
        val saved = mutableListOf<Unit>()
        val j1 = collectMessages(messages); val j2 = collectSaved(saved)
        assertFalse(save(bio = "a".repeat(200)))
        assertTrue(auth.profileUpdates.isEmpty())
        assertEquals(listOf("Hakkımda en fazla 160 karakter olabilir."), messages)
        assertTrue(saved.isEmpty())
        j1.cancel(); j2.cancel()
    }

    @Test
    fun saveProfile_invalidSocials_skipsEverything() = runTest(UnconfinedTestDispatcher()) {
        viewModel.load("")
        val messages = mutableListOf<String>()
        val j = collectMessages(messages)
        assertFalse(save(bio = "Yeni", x = "a".repeat(16)))
        assertTrue(auth.profileUpdates.isEmpty()) // detaylar da yazılmaz
        assertEquals(listOf("X kullanıcı adı en fazla 15 karakter olabilir ve yalnızca harf, rakam ve _ içerebilir."), messages)
        j.cancel()
    }

    @Test
    fun saveProfile_socialsAndSwitch_updatesStateInOneCall() = runTest(UnconfinedTestDispatcher()) {
        viewModel.load("")
        assertTrue(save(ig = "@ayse", public = false))
        val u = auth.profileUpdates.single()
        assertEquals(null, u.details)
        assertEquals(SocialLinks(instagram = "ayse"), u.links)
        assertEquals(false, u.socialsPublic)
        val s = viewModel.state.value as ProfileState.Loaded
        assertEquals(SocialLinks(instagram = "ayse"), s.socials)
        assertFalse(s.socialsPublic)
    }

    @Test
    fun saveProfile_failure_keepsSheetOpen_noSavedEvent() = runTest(UnconfinedTestDispatcher()) {
        auth.updateProfileResult = Result.failure(Exception("PERMISSION_DENIED"))
        viewModel.load("")
        val messages = mutableListOf<String>()
        val saved = mutableListOf<Unit>()
        val j1 = collectMessages(messages); val j2 = collectSaved(saved)
        assertTrue(save(bio = "Gezgin"))
        assertEquals(listOf("Kaydedilemedi, tekrar dene."), messages)
        assertTrue(saved.isEmpty())
        assertEquals("", (viewModel.state.value as ProfileState.Loaded).profile.bio)
        assertFalse(viewModel.profileSaving.value) // tekrar denenebilir
        j1.cancel(); j2.cancel()
    }

    @Test
    fun saveProfile_commitTimeout_treatedAsQueuedOffline() = runTest(UnconfinedTestDispatcher()) {
        auth.updateProfileHangs = true
        viewModel.load("")
        val messages = mutableListOf<String>()
        val saved = mutableListOf<Unit>()
        val j1 = collectMessages(messages); val j2 = collectSaved(saved)
        assertTrue(save(city = "Van"))
        assertTrue(viewModel.profileSaving.value)
        assertTrue(saved.isEmpty())
        testScheduler.advanceTimeBy(10_001)
        testScheduler.runCurrent()
        assertFalse(viewModel.profileSaving.value)
        assertEquals(listOf("Bağlantı yok; bağlanınca kaydedilecek."), messages)
        assertEquals(1, saved.size)
        assertEquals("Van", (viewModel.state.value as ProfileState.Loaded).profile.city)
        j1.cancel(); j2.cancel()
    }

    @Test
    fun saveProfile_whileSaving_ignoresSecondTap() = runTest(UnconfinedTestDispatcher()) {
        auth.updateProfileHangs = true
        viewModel.load("")
        assertTrue(save(city = "Van"))
        assertFalse(save(city = "Bolu"))
        assertEquals(1, auth.profileUpdates.size)
        testScheduler.advanceTimeBy(10_001)
    }

    // --- Sosyal bağlantılar okunamadı (ağ hatası) ---

    @Test
    fun socialsLoadFailure_marksNotLoaded() {
        auth.socialsError = Exception("unavailable")
        viewModel.load("")
        val s = viewModel.state.value as ProfileState.Loaded
        assertFalse(s.socialsLoaded)
        assertEquals(null, s.socials)
    }

    @Test
    fun socialsLoadFailure_emptyFields_doNotTouchSocials() = runTest(UnconfinedTestDispatcher()) {
        auth.socialsError = Exception("unavailable")
        viewModel.load("")
        assertTrue(save(bio = "Yeni hakkımda"))
        val u = auth.profileUpdates.single()
        assertEquals(null, u.links)
        assertEquals(null, u.socialsPublic)
    }

    @Test
    fun socialsLoadFailure_userTypesSocial_isWritten() = runTest(UnconfinedTestDispatcher()) {
        auth.socialsError = Exception("unavailable")
        viewModel.load("")
        assertTrue(save(x = "ayse"))
        assertEquals(SocialLinks(x = "ayse"), auth.profileUpdates.single().links)
        assertTrue((viewModel.state.value as ProfileState.Loaded).socialsLoaded)
    }

    @Test
    fun hiddenSocials_isNotAFailure() {
        auth.profile = UserProfile("uid2", "Mehmet", 5L, socialsPublic = false)
        auth.hiddenSocials += "uid2"
        viewModel.load("uid2")
        assertTrue((viewModel.state.value as ProfileState.Loaded).socialsLoaded)
    }

    // --- Hata ekranı ---

    @Test
    fun loadError_ownProfile_isMeTrue_andRetryReloads() {
        auth.profileError = Exception("ağ")
        viewModel.load("")
        val err = viewModel.state.value as ProfileState.Error
        assertTrue(err.isMe)
        auth.profileError = null
        viewModel.retry()
        assertTrue(viewModel.state.value is ProfileState.Loaded)
    }

    @Test
    fun loadError_otherProfile_isMeFalse() {
        auth.profileError = Exception("ağ")
        viewModel.load("uid2")
        assertFalse((viewModel.state.value as ProfileState.Error).isMe)
    }

    @Test
    fun load_cancelsPreviousLoad_lastRequestWins() = runTest(UnconfinedTestDispatcher()) {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        auth.profileGate = gate
        auth.profile = UserProfile("uid2", "Mehmet", 5L)
        viewModel.load("uid2")      // askıda kalır
        auth.profileGate = null
        auth.profile = UserProfile("uid1", "Ayşe", 1L)
        viewModel.load("")          // öncekini iptal eder
        gate.complete(Unit)
        assertEquals("Ayşe", (viewModel.state.value as ProfileState.Loaded).profile.displayName)
    }

    // --- Profil fotoğrafı ---

    @Test
    fun setPhoto_encodesUploadsAndShowsIt() = runTest(UnconfinedTestDispatcher()) {
        viewModel.load("")
        val messages = mutableListOf<String>()
        val job = launch { viewModel.message.collect { messages += it } }
        viewModel.setPhoto("content://foto/1")
        assertEquals(listOf("content://foto/1"), photos.calls)
        assertEquals("BASE64DATA", auth.updatedPhoto)
        assertEquals("BASE64DATA", (viewModel.state.value as ProfileState.Loaded).profile.photo)
        assertEquals(listOf("Profil fotoğrafın güncellendi."), messages)
        assertFalse(viewModel.photoBusy.value)
        job.cancel()
    }

    @Test
    fun setPhoto_unreadableImage_showsErrorAndDoesNotUpload() = runTest(UnconfinedTestDispatcher()) {
        photos.result = null
        viewModel.load("")
        val messages = mutableListOf<String>()
        val job = launch { viewModel.message.collect { messages += it } }
        viewModel.setPhoto("content://bozuk")
        assertEquals(null, auth.updatedPhoto)
        assertEquals(listOf("Fotoğraf okunamadı, başka bir fotoğraf dene."), messages)
        job.cancel()
    }

    @Test
    fun setPhoto_uploadFails_showsTurkishError() = runTest(UnconfinedTestDispatcher()) {
        auth.updatePhotoResult = Result.failure(Exception("PERMISSION_DENIED"))
        viewModel.load("")
        val messages = mutableListOf<String>()
        val job = launch { viewModel.message.collect { messages += it } }
        viewModel.setPhoto("content://foto/1")
        assertEquals(listOf("Fotoğraf kaydedilemedi, tekrar dene."), messages)
        assertEquals("", (viewModel.state.value as ProfileState.Loaded).profile.photo)
        job.cancel()
    }

    @Test
    fun removePhoto_clearsIt() {
        auth.profile = auth.profile?.copy(photo = "OLD")
        viewModel.load("")
        viewModel.removePhoto()
        assertEquals("", auth.updatedPhoto)
        assertEquals("", (viewModel.state.value as ProfileState.Loaded).profile.photo)
    }

    // --- Sosyal medya ---

    @Test
    fun ownPrivateSocials_visibleToOwner() {
        auth.profile = UserProfile("uid1", "Ayşe", 1L, socialsPublic = false)
        auth.socials["uid1"] = SocialLinks(x = "ayse")
        viewModel.load("")
        val s = viewModel.state.value as ProfileState.Loaded
        assertEquals(SocialLinks(x = "ayse"), s.socials)
        assertFalse(s.socialsPublic)
    }

    @Test
    fun otherPrivateSocials_areHidden() {
        auth.profile = UserProfile("uid2", "Mehmet", 5L, socialsPublic = false, instagram = "eski")
        auth.socials["uid2"] = SocialLinks(x = "mehmet")
        auth.hiddenSocials += "uid2"
        viewModel.load("uid2")
        assertEquals(null, (viewModel.state.value as ProfileState.Loaded).socials)
    }

    @Test
    fun otherPublicSocials_shown_withLegacyInstagramFallback() {
        auth.profile = UserProfile("uid2", "Mehmet", 5L, instagram = "eski")
        auth.socials["uid2"] = SocialLinks(x = "mehmet")
        viewModel.load("uid2")
        assertEquals(SocialLinks(instagram = "eski", x = "mehmet"),
            (viewModel.state.value as ProfileState.Loaded).socials)
    }

    @Test
    fun deleteAccount_success_cleansLocalAndSignsOut() = runTest(UnconfinedTestDispatcher()) {
        var signedOut = false
        val job = launch { viewModel.signedOut.collect { signedOut = true } }
        viewModel.deleteAccount("gizli123")
        assertEquals(listOf("gizli123"), auth.deleteAccountPasswords)
        assertEquals(1, notes.signOutCalls)
        assertTrue(signedOut)
        assertTrue(viewModel.deleting.value) // başarıda ilerleme açık kalır, uygulama yeniden başlar
        job.cancel()
    }

    @Test
    fun deleteAccount_wrongPassword_showsErrorAndKeepsAccount() = runTest(UnconfinedTestDispatcher()) {
        auth.deleteAccountResult = Result.failure(Exception("Şifre yanlış."))
        val errors = mutableListOf<String>()
        val job = launch { viewModel.deleteError.collect { errors.add(it) } }
        viewModel.deleteAccount("yanlis")
        assertEquals(listOf("Şifre yanlış."), errors)
        assertEquals(0, notes.signOutCalls)
        assertFalse(viewModel.deleting.value)
        job.cancel()
    }

    @Test
    fun deleteAccount_blankPassword_doesNotCallRepository() = runTest(UnconfinedTestDispatcher()) {
        val errors = mutableListOf<String>()
        val job = launch { viewModel.deleteError.collect { errors.add(it) } }
        viewModel.deleteAccount("  ")
        assertEquals(listOf("Şifreni gir."), errors)
        assertTrue(auth.deleteAccountPasswords.isEmpty())
        job.cancel()
    }

    @Test
    fun deleteAccount_whileRunning_ignoresSecondTap() = runTest(UnconfinedTestDispatcher()) {
        auth.deleteAccountGate = kotlinx.coroutines.CompletableDeferred()
        viewModel.deleteAccount("a1b2c3")
        assertTrue(viewModel.deleting.value)
        viewModel.deleteAccount("a1b2c3")
        assertEquals(1, auth.deleteAccountPasswords.size)
        auth.deleteAccountGate!!.complete(Unit)
    }

    @Test
    fun moderationCount_onlyForAdmin() {
        viewModel.refreshModeration()
        assertEquals(null, viewModel.moderationCount.value)
        assertEquals(0, moderation.queueCalls)
        moderation.admin = true
        viewModel.refreshModeration()
        assertEquals(0, viewModel.moderationCount.value)
    }
}
