package com.example.geonote.data.repository

import com.example.geonote.data.model.ProfileDetails
import com.example.geonote.data.model.SocialLinks
import com.example.geonote.data.model.UserProfile

interface AuthRepository {
    // Anonim oturum için null döner.
    val currentUserId: String?
    val isEmailVerified: Boolean

    suspend fun register(displayName: String, email: String, password: String): Result<Unit>
    suspend fun login(email: String, password: String): Result<Unit>
    suspend fun sendPasswordReset(email: String): Result<Unit>
    suspend fun resendVerification(): Result<Unit>
    suspend fun refreshVerification(): Result<Boolean>
    suspend fun getProfile(uid: String): UserProfile?
    suspend fun myDisplayName(): String?
    // false: adım onay bekliyor/reddedildi; herkese açık anılarım önce yöneticiye gider
    suspend fun isMyNameApproved(): Boolean
    suspend fun createProfile(displayName: String): Result<Unit>
    // Tek WriteBatch: ya hepsi yazılır ya hiçbiri. null olan parça yazılmaz.
    // Zaman aşımı çağıranın işidir (çevrimdışıyken commit dönmez, yazma Firestore kuyruğunda kalır).
    suspend fun updateProfile(details: ProfileDetails?, links: SocialLinks?, socialsPublic: Boolean?): Result<Unit>
    // Boş metin fotoğrafı kaldırır
    suspend fun updateProfilePhoto(base64: String): Result<Unit>
    // Gizli (izin yok) veya belge yoksa success(null); ağ vb. başka hata failure.
    suspend fun getSocialLinks(uid: String): Result<SocialLinks?>
    // Google Play hesap silme: şifreyle yeniden doğrular, anıları + profil + sosyal bağlantıları siler,
    // sonra Firebase hesabını kaldırır. Yerel temizlik çağıranın işidir (GeoNoteRepository.signOut).
    // Hata mesajı kullanıcıya gösterilecek Türkçe metindir ("Şifre yanlış.", "Bağlantı yok…").
    suspend fun deleteAccount(password: String): Result<Unit>
    fun signOut()
}
