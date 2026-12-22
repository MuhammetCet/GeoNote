package com.example.geonote.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geonote.data.moderation.ContentFilter
import com.example.geonote.data.moderation.Verdict
import com.example.geonote.data.repository.AuthRepository
import com.example.geonote.data.repository.GeoNoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val geoNoteRepository: GeoNoteRepository
) : ViewModel() {

    private val _state = MutableStateFlow<AuthState>(AuthState.Idle)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    val isLoggedIn: Boolean get() = authRepository.currentUserId != null

    fun login(email: String, password: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) return fail("E-posta boş olamaz.")
        if (password.isEmpty()) return fail("Şifre boş olamaz.")
        _state.value = AuthState.Loading
        viewModelScope.launch {
            authRepository.login(cleanEmail, password)
                .onSuccess { resolveProfile() }
                .onFailure { fail(it.message ?: GENERIC_ERROR) }
        }
    }

    fun register(displayName: String, email: String, password: String) {
        val name = displayName.trim()
        val cleanEmail = email.trim()
        if (!isNameValid(name)) return fail(NAME_ERROR)
        if (ContentFilter.checkName(name) == Verdict.BANNED) return fail(NAME_BANNED)
        if (cleanEmail.isEmpty()) return fail("E-posta boş olamaz.")
        if (password.isEmpty()) return fail("Şifre boş olamaz.")
        // Yeni hesaplarda güçlü şifre: en az 8 karakter, harf ve rakam (girişte uygulanmaz)
        if (!isStrongPassword(password)) return fail(PASSWORD_RULE)
        _state.value = AuthState.Loading
        viewModelScope.launch {
            authRepository.register(name, cleanEmail, password)
                // Repository profili zaten yazdı; tekrar kontrol etmeye gerek yok
                .onSuccess { loggedIn() }
                .onFailure { fail(it.message ?: GENERIC_ERROR) }
        }
    }

    fun resetPassword(email: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) return fail("E-posta boş olamaz.")
        _state.value = AuthState.Loading
        viewModelScope.launch {
            authRepository.sendPasswordReset(cleanEmail)
                .onSuccess {
                    _state.value = AuthState.Message("Şifre sıfırlama bağlantısı e-postana gönderildi.")
                }
                .onFailure { fail(it.message ?: GENERIC_ERROR) }
        }
    }

    fun completeProfile(displayName: String) {
        val name = displayName.trim()
        if (!isNameValid(name)) return fail(NAME_ERROR)
        if (ContentFilter.checkName(name) == Verdict.BANNED) return fail(NAME_BANNED)
        _state.value = AuthState.Loading
        viewModelScope.launch {
            authRepository.createProfile(name)
                .onSuccess { loggedIn() }
                .onFailure { fail(it.message ?: GENERIC_ERROR) }
        }
    }

    // Ekran açıldığında zaten giriş yapılmışsa profili kontrol eder
    fun checkSession() {
        if (_state.value != AuthState.Idle || !isLoggedIn) return
        _state.value = AuthState.Loading
        viewModelScope.launch { resolveProfile() }
    }

    // Profil yok -> NeedsProfile; hata -> Error (hata durumunda asla NeedsProfile değil)
    private suspend fun resolveProfile() {
        val uid = authRepository.currentUserId ?: return fail(GENERIC_ERROR)
        val next = try {
            if (authRepository.getProfile(uid) == null) AuthState.NeedsProfile else AuthState.LoggedIn
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuthState.Error(PROFILE_LOOKUP_ERROR)
        }
        if (next == AuthState.LoggedIn) loggedIn() else _state.value = next
    }

    // Fragment hemen kapanıp viewModelScope iptal olacağı için senkronizasyon NonCancellable başlar
    private fun loggedIn() {
        _state.value = AuthState.LoggedIn
        viewModelScope.launch(NonCancellable) { geoNoteRepository.onLoggedIn() }
    }

    private fun isStrongPassword(p: String) =
        p.length >= 8 && p.any { it.isLetter() } && p.any { it.isDigit() }

    private fun isNameValid(name: String) = NAME_REGEX.matches(name)

    private fun fail(message: String) {
        _state.value = AuthState.Error(message)
    }

    private companion object {
        const val PASSWORD_RULE = "Şifre en az 8 karakter olmalı ve harf ile rakam içermeli."
        const val NAME_BANNED = "Bu görünen ad uygunsuz bir ifade içeriyor. Başka bir ad seç."
        const val NAME_ERROR =
            "Görünen ad 3-30 karakter olmalı; harf, rakam, boşluk, nokta ve alt çizgi kullanabilirsin."
        // Firestore kuralındaki regex ile aynı olmalı
        val NAME_REGEX = Regex("^[A-Za-zÇĞİÖŞÜçğıöşü0-9 ._]{3,30}$")
        const val GENERIC_ERROR = "Bir hata oluştu. Tekrar dene."
        const val PROFILE_LOOKUP_ERROR =
            "Profil bilgileri alınamadı. İnternet bağlantını kontrol edip tekrar dene."
    }
}
