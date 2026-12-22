package com.example.geonote.ui.auth

import com.example.geonote.MainDispatcherRule
import com.example.geonote.testing.FakeAuthRepository
import com.example.geonote.testing.FakeGeoNoteRepository
import com.example.geonote.data.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class AuthViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private lateinit var repo: FakeAuthRepository
    private lateinit var notesRepo: FakeGeoNoteRepository
    private lateinit var viewModel: AuthViewModel

    private val nameError = AuthState.Error("Görünen ad 3-30 karakter olmalı; harf, rakam, boşluk, nokta ve alt çizgi kullanabilirsin.")

    @Before
    fun setUp() {
        repo = FakeAuthRepository()
        notesRepo = FakeGeoNoteRepository()
        viewModel = AuthViewModel(repo, notesRepo)
    }

    @Test
    fun login_blankEmail_showsError() {
        viewModel.login("   ", "123456")
        assertEquals(AuthState.Error("E-posta boş olamaz."), viewModel.state.value)
    }

    @Test
    fun register_shortName_showsError() {
        viewModel.register("A", "a@b.com", "123456")
        assertEquals(nameError, viewModel.state.value)
    }

    @Test
    fun register_twoCharName_showsError() {
        viewModel.register("Al", "a@b.com", "gezi2026")
        assertEquals(nameError, viewModel.state.value)
    }

    @Test
    fun register_nameWithSpecialChars_showsError() {
        viewModel.register("Ayşe<script>", "a@b.com", "gezi2026")
        assertEquals(nameError, viewModel.state.value)
        viewModel.register("Ayşe 😀", "a@b.com", "gezi2026")
        assertEquals(nameError, viewModel.state.value)
    }

    @Test
    fun register_turkishNameWithDotAndSpace_isAccepted() {
        viewModel.register("Çağrı Ö_güt.1", "a@b.com", "gezi2026")
        assertEquals("Çağrı Ö_güt.1", repo.registeredName)
    }

    @Test
    fun register_longName_showsError() {
        viewModel.register("a".repeat(31), "a@b.com", "123456")
        assertEquals(nameError, viewModel.state.value)
    }

    @Test
    fun login_success_emitsLoggedIn() {
        repo.profile = UserProfile("uid1", "Ayşe")
        viewModel.login("a@b.com", "123456")
        assertEquals(AuthState.LoggedIn, viewModel.state.value)
    }

    @Test
    fun login_failure_emitsRepositoryMessage() {
        repo.loginResult = Result.failure(Exception("E-posta veya şifre hatalı."))
        viewModel.login("a@b.com", "123456")
        assertEquals(AuthState.Error("E-posta veya şifre hatalı."), viewModel.state.value)
    }

    @Test
    fun resetPassword_success_emitsMessage() {
        viewModel.resetPassword("a@b.com")
        assertEquals(
            AuthState.Message("Şifre sıfırlama bağlantısı e-postana gönderildi."),
            viewModel.state.value
        )
    }

    @Test
    fun register_success_emitsLoggedIn() {
        viewModel.register("  Ayşe  ", "a@b.com", "gezi2026")
        assertEquals("Ayşe", repo.registeredName)
        assertEquals(AuthState.LoggedIn, viewModel.state.value)
    }

    @Test
    fun register_profileSaveFailure_showsError() {
        val msg = "Hesabın oluşturuldu ama profilin kaydedilemedi. Giriş yapıp tekrar dene."
        repo.registerResult = Result.failure(Exception(msg))
        viewModel.register("Ayşe", "a@b.com", "gezi2026")
        assertEquals(AuthState.Error(msg), viewModel.state.value)
    }

    @Test
    fun login_withoutProfile_emitsNeedsProfile() {
        repo.profile = null
        viewModel.login("a@b.com", "123456")
        assertEquals(AuthState.NeedsProfile, viewModel.state.value)

        viewModel.completeProfile("Ayşe")
        assertEquals("Ayşe", repo.createdProfileName)
        assertEquals(AuthState.LoggedIn, viewModel.state.value)
    }

    @Test
    fun completeProfile_invalidName_showsError() {
        viewModel.completeProfile("A")
        assertEquals(nameError, viewModel.state.value)
    }

    @Test
    fun login_profileLookupFails_emitsErrorNotNeedsProfile() {
        repo.profileError = RuntimeException("ağ yok")
        viewModel.login("a@b.com", "123456")
        val state = viewModel.state.value
        assertTrue(state is AuthState.Error)
        assertEquals(
            "Profil bilgileri alınamadı. İnternet bağlantını kontrol edip tekrar dene.",
            (state as AuthState.Error).message
        )
    }

    @Test
    fun checkSession_loggedInWithProfile_emitsLoggedIn() {
        repo.currentUserId = "uid1"
        repo.profile = UserProfile("uid1", "Ayşe")
        viewModel.checkSession()
        assertEquals(AuthState.LoggedIn, viewModel.state.value)
    }

    @Test
    fun checkSession_anonymous_staysIdle() {
        viewModel.checkSession()
        assertEquals(AuthState.Idle, viewModel.state.value)
    }

    @Test
    fun login_success_callsOnLoggedInOnce() {
        repo.profile = UserProfile("uid1", "Ayşe")
        viewModel.login("a@b.com", "123456")
        assertEquals(1, notesRepo.onLoggedInCalls)
    }

    @Test
    fun needsProfile_doesNotCallOnLoggedIn_untilProfileCompleted() {
        repo.profile = null
        viewModel.login("a@b.com", "123456")
        assertEquals(0, notesRepo.onLoggedInCalls)
        viewModel.completeProfile("Ayşe")
        assertEquals(1, notesRepo.onLoggedInCalls)
    }

    @Test
    fun error_doesNotCallOnLoggedIn() {
        repo.loginResult = Result.failure(Exception("hata"))
        viewModel.login("a@b.com", "123456")
        assertEquals(0, notesRepo.onLoggedInCalls)
    }

    @Test
    fun checkSession_loggedIn_callsOnLoggedInOnce() {
        repo.currentUserId = "uid1"
        repo.profile = UserProfile("uid1", "Ayşe")
        viewModel.checkSession()
        viewModel.checkSession() // Idle değil: ikinci çağrı etkisiz
        assertEquals(1, notesRepo.onLoggedInCalls)
    }

    @Test
    fun checkSession_notIdle_doesNothing() {
        repo.loginResult = Result.failure(Exception("hata"))
        viewModel.login("a@b.com", "123456") // Error durumu
        repo.currentUserId = "uid1"
        viewModel.checkSession()
        assertTrue(viewModel.state.value is AuthState.Error)
    }

    // --- Kayıtta güçlü şifre ---

    @Test
    fun register_shortPassword_showsError() {
        viewModel.register("Ayşe", "a@b.com", "ab12")
        assertEquals(AuthState.Error("Şifre en az 8 karakter olmalı ve harf ile rakam içermeli."), viewModel.state.value)
    }

    @Test
    fun register_onlyDigits_showsError() {
        viewModel.register("Ayşe", "a@b.com", "12345678")
        assertEquals(AuthState.Error("Şifre en az 8 karakter olmalı ve harf ile rakam içermeli."), viewModel.state.value)
    }

    @Test
    fun login_oldShortPassword_stillAllowed() {
        // Eski hesaplar 6 karakterle açılmış olabilir: kural yalnız kayıtta uygulanır
        viewModel.login("a@b.com", "123456")
        assertTrue(viewModel.state.value is AuthState.LoggedIn || viewModel.state.value is AuthState.NeedsProfile)
    }
}
