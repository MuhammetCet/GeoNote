package com.example.geonote.ui.auth

// Giriş/Kayıt ekranının durumu; fragment sadece bunu çizer.
sealed class AuthState {
    object Idle : AuthState()
    object Loading : AuthState()
    object LoggedIn : AuthState()
    // Giriş yapıldı ama users/{uid} profili yok: ekran sadece ad ister.
    object NeedsProfile : AuthState()
    data class Message(val text: String) : AuthState()
    data class Error(val message: String) : AuthState()
}
