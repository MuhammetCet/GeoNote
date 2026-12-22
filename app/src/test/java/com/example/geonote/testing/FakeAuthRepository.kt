package com.example.geonote.testing

import com.example.geonote.data.model.ProfileDetails
import com.example.geonote.data.model.SocialLinks
import com.example.geonote.data.model.UserProfile
import com.example.geonote.data.repository.AuthRepository

class FakeAuthRepository : AuthRepository {
    override var currentUserId: String? = null
    override var isEmailVerified: Boolean = false

    var loginResult: Result<Unit> = Result.success(Unit)
    var registerResult: Result<Unit> = Result.success(Unit)
    var resetResult: Result<Unit> = Result.success(Unit)
    var createProfileResult: Result<Unit> = Result.success(Unit)

    // null = profil yok; profileError doluysa getProfile fırlatır
    var profile: UserProfile? = null
    var profileError: Exception? = null

    var registeredName: String? = null
    var createdProfileName: String? = null

    override suspend fun register(displayName: String, email: String, password: String): Result<Unit> {
        registeredName = displayName
        if (registerResult.isSuccess) currentUserId = "uid1"
        return registerResult
    }

    override suspend fun login(email: String, password: String): Result<Unit> {
        if (loginResult.isSuccess) currentUserId = "uid1"
        return loginResult
    }

    override suspend fun sendPasswordReset(email: String): Result<Unit> = resetResult
    override suspend fun resendVerification(): Result<Unit> = Result.success(Unit)
    // Yenilemeden sonra doğrulanmış sayılacak değer
    var refreshResult: Result<Boolean> = Result.success(false)
    override suspend fun refreshVerification(): Result<Boolean> = refreshResult.also {
        it.onSuccess { verified -> isEmailVerified = verified }
    }

    // Doluysa getProfile bu değer tamamlanana kadar bekler (iptal testi)
    var profileGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    override suspend fun getProfile(uid: String): UserProfile? {
        profileGate?.await()
        profileError?.let { throw it }
        return profile
    }

    var displayNameError: Exception? = null
    var signOutCalls = 0
    var onSignOut: (() -> Unit)? = null

    override suspend fun myDisplayName(): String? {
        displayNameError?.let { throw it }
        return profile?.displayName
    }

    var nameApproved = true
    override suspend fun isMyNameApproved(): Boolean = nameApproved

    override suspend fun createProfile(displayName: String): Result<Unit> {
        createdProfileName = displayName
        return createProfileResult
    }

    var deleteAccountResult: Result<Unit> = Result.success(Unit)
    var deleteAccountGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    val deleteAccountPasswords = mutableListOf<String>()
    override suspend fun deleteAccount(password: String): Result<Unit> {
        deleteAccountPasswords += password
        deleteAccountGate?.await()
        if (deleteAccountResult.isSuccess) currentUserId = null
        return deleteAccountResult
    }

    override fun signOut() {
        onSignOut?.invoke()
        signOutCalls++
        currentUserId = null
    }

    var updateProfileResult: Result<Unit> = Result.success(Unit)
    // Doluysa updateProfile sonsuza dek bekler (çevrimdışı commit)
    var updateProfileHangs = false
    class ProfileUpdate(val details: ProfileDetails?, val links: SocialLinks?, val socialsPublic: Boolean?)
    val profileUpdates = mutableListOf<ProfileUpdate>()
    override suspend fun updateProfile(
        details: ProfileDetails?, links: SocialLinks?, socialsPublic: Boolean?
    ): Result<Unit> {
        profileUpdates += ProfileUpdate(details, links, socialsPublic)
        if (updateProfileHangs) kotlinx.coroutines.awaitCancellation()
        if (updateProfileResult.isSuccess) {
            if (details != null) {
                profile = profile?.copy(bio = details.bio, city = details.city, interests = details.interests)
            }
            if (links != null) currentUserId?.let { socials[it] = links }
            if (links != null || socialsPublic != null) {
                profile = profile?.copy(
                    socialsPublic = socialsPublic ?: profile?.socialsPublic ?: true,
                    instagram = if (links != null) "" else profile?.instagram.orEmpty())
            }
        }
        return updateProfileResult
    }

    var updatePhotoResult: Result<Unit> = Result.success(Unit)
    var updatedPhoto: String? = null
    override suspend fun updateProfilePhoto(base64: String): Result<Unit> {
        updatedPhoto = base64
        if (updatePhotoResult.isSuccess) profile = profile?.copy(photo = base64)
        return updatePhotoResult
    }

    // uid -> sosyal bağlantılar; hiddenSocials'daki uid'ler için success(null) döner (gizli)
    val socials = mutableMapOf<String, SocialLinks>()
    val hiddenSocials = mutableSetOf<String>()
    // Doluysa getSocialLinks bu hatayla başarısız olur (ağ hatası)
    var socialsError: Exception? = null
    override suspend fun getSocialLinks(uid: String): Result<SocialLinks?> {
        socialsError?.let { return Result.failure(it) }
        return Result.success(if (uid in hiddenSocials) null else socials[uid])
    }
}
