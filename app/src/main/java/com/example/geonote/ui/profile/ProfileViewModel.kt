package com.example.geonote.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geonote.data.model.ProfileDetails
import com.example.geonote.data.model.SocialLinks
import com.example.geonote.data.repository.AuthRepository
import com.example.geonote.data.repository.BlockRepository
import com.example.geonote.data.repository.BlockedUser
import com.example.geonote.data.repository.DiscoverRepository
import com.example.geonote.data.repository.DiscoverError
import com.example.geonote.data.repository.ModerationRepository
import com.example.geonote.data.repository.PhotoEncoder
import com.example.geonote.data.repository.GeoNoteRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val geoNoteRepository: GeoNoteRepository,
    private val discoverRepository: DiscoverRepository,
    private val photoEncoder: PhotoEncoder,
    private val blocks: BlockRepository,
    private val moderation: ModerationRepository
) : ViewModel() {

    // Fotoğraf hazırlanıp yüklenirken avatarın üstünde ilerleme göstermek için
    private val _photoBusy = MutableStateFlow(false)
    val photoBusy: StateFlow<Boolean> = _photoBusy.asStateFlow()

    private val _state = MutableStateFlow<ProfileState>(ProfileState.Loading)
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    // Gönderilmemiş not sayısı: fragment onay penceresi gösterir
    // Channel: dinleyici o an yokken (ekran dönerken) bile olay kaybolmaz
    private val _signOutWarning = Channel<Int>(Channel.BUFFERED)
    val signOutWarning: Flow<Int> = _signOutWarning.receiveAsFlow()

    private val _signedOut = Channel<Unit>(Channel.BUFFERED)
    val signedOut: Flow<Unit> = _signedOut.receiveAsFlow()

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val message: SharedFlow<String> = _message.asSharedFlow()

    // Hesap silme: sürerken pencerede ilerleme, hata satır içi gösterilir
    private val _deleting = MutableStateFlow(false)
    val deleting: StateFlow<Boolean> = _deleting.asStateFlow()

    private val _deleteError = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val deleteError: SharedFlow<String> = _deleteError.asSharedFlow()

    private var loadJob: Job? = null
    private var lastUserId: String = ""

    // Kaydetme sürerken Kaydet düğmesi kapalı, pencere açık
    private val _profileSaving = MutableStateFlow(false)
    val profileSaving: StateFlow<Boolean> = _profileSaving.asStateFlow()

    // Kaydetme bitince (başarı ya da çevrimdışı kuyruk) pencereyi kapatmak için tek seferlik olay
    // SharedFlow: pencere kapalıyken yayınlanan olay sonraki pencereyi kapatmasın
    private val _profileSaved = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val profileSaved: SharedFlow<Unit> = _profileSaved.asSharedFlow()

    // Hata ekranındaki "Tekrar dene"
    fun retry() = load(lastUserId)

    // userId boşsa kendi profilim
    fun load(userId: String) {
        lastUserId = userId
        loadJob?.cancel()
        val myUid = authRepository.currentUserId
        val uid = userId.ifEmpty { myUid }
        if (uid == null) {
            _state.value = ProfileState.Error(LOAD_ERROR, isMe = userId.isEmpty())
            return
        }
        val isMe = uid == myUid
        _state.value = ProfileState.Loading
        loadJob = viewModelScope.launch {
            _state.value = try {
                val profile = authRepository.getProfile(uid)
                if (profile == null) {
                    ProfileState.Error("Profil bulunamadı.", isMe)
                } else {
                    // Anılar yüklenemezse profil yine de gösterilir
                    val publicNotes = discoverRepository.userPublicNotes(uid).getOrElse {
                        _message.tryEmit("Anılar yüklenemedi.")
                        emptyList()
                    }
                    val fetched = try {
                        authRepository.getSocialLinks(uid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                    val socialsLoaded = fetched.isSuccess
                    if (!isMe) blocks.ensureLoaded()
                    val hidesFromMe = !isMe && uid in blocks.blockedBy.value
                    // Eski users.instagram alanı yedek; başkasına yalnızca herkese açıksa gösterilir
                    val visible = isMe || profile.socialsPublic
                    val socials = if (!visible) null else {
                        val base = fetched.getOrNull() ?: SocialLinks()
                        base.copy(instagram = base.instagram.ifEmpty { profile.instagram })
                    }.takeUnless { it?.isEmpty == true }
                    ProfileState.Loaded(
                        profile = profile,
                        socials = socials,
                        socialsPublic = profile.socialsPublic,
                        socialsLoaded = socialsLoaded,
                        isMe = isMe,
                        isBlocked = !isMe && blocks.blocked.value.any { it.uid == uid },
                        isVerified = isMe && authRepository.isEmailVerified,
                        publicNotes = if (hidesFromMe) emptyList() else publicNotes,
                        stats = ProfileStats(
                            notes = if (isMe) geoNoteRepository.getAllNotes().first().size else null,
                            publicNotes = if (hidesFromMe) 0 else publicNotes.size,
                            helpfulReceived = publicNotes.sumOf { it.helpfulCount }
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProfileState.Error(LOAD_ERROR, isMe)
            }
        }
    }

    // Engellenenler penceresi: liste hazır olunca bir kez yayılır
    private val _blockedList = Channel<List<BlockedUser>>(Channel.BUFFERED)
    val blockedList: Flow<List<BlockedUser>> = _blockedList.receiveAsFlow()

    fun requestBlockedList() {
        viewModelScope.launch {
            blocks.ensureLoaded()
            _blockedList.trySend(blocks.blocked.value)
        }
    }

    fun unblock(user: BlockedUser) {
        viewModelScope.launch {
            blocks.unblock(user.uid)
                .onSuccess { _message.tryEmit("${user.name} için engel kaldırıldı.") }
                .onFailure { _message.tryEmit(GENERIC_ERROR) }
        }
    }

    // Yönetim düğmesi: null = yönetici değil, sayı = bekleyen iş
    private val _moderationCount = MutableStateFlow<Int?>(null)
    val moderationCount: StateFlow<Int?> = _moderationCount.asStateFlow()

    fun refreshModeration() {
        viewModelScope.launch {
            _moderationCount.value =
                if (moderation.isAdmin()) moderation.queue().getOrNull()?.size ?: 0 else null
        }
    }

    private var reportInFlight = false

    fun reportUser(reason: String) {
        val current = _state.value as? ProfileState.Loaded ?: return
        if (current.isMe || reportInFlight) return
        if (!authRepository.isEmailVerified) {
            _message.tryEmit("Bunun için önce e-postanı doğrula (Profil sekmesi).")
            return
        }
        reportInFlight = true
        viewModelScope.launch {
            try {
                val error = discoverRepository.reportUser(current.profile.uid, reason).exceptionOrNull()
                _message.tryEmit(when (error) {
                    null -> "Şikayetin alındı, teşekkürler."
                    is DiscoverError.AlreadyReported -> "Bu kişiyi zaten bildirdin."
                    is DiscoverError.Queued -> "Bağlantı yok; bağlanınca gönderilecek."
                    else -> "Şikayet gönderilemedi, tekrar dene."
                })
            } finally {
                reportInFlight = false
            }
        }
    }

    private var blockInFlight = false

    // Başkasının profilindeki düğme: engelle / engeli kaldır
    fun toggleBlock() {
        val current = _state.value as? ProfileState.Loaded ?: return
        if (current.isMe || blockInFlight) return
        blockInFlight = true
        val uid = current.profile.uid
        viewModelScope.launch {
            try {
                val result = if (current.isBlocked) blocks.unblock(uid)
                else blocks.block(uid, current.profile.displayName)
                val shown = _state.value as? ProfileState.Loaded
                if (result.isFailure) _message.tryEmit(GENERIC_ERROR)
                else if (shown?.profile?.uid == uid) _state.value = shown.copy(isBlocked = !current.isBlocked)
            } finally {
                blockInFlight = false
            }
        }
    }

    // Kişisel bilgiler + sosyal medya tek seferde kaydedilir (tek WriteBatch: ya hepsi ya hiçbiri).
    // Geçersizse mesaj yayar ve false döner (pencere açık kalır). Yalnız değişenler yazılır.
    // Pencere, profileSaved olayıyla kapanır.
    fun saveProfile(
        bio: String, city: String, interests: List<String>,
        instagram: String, x: String, tiktok: String, facebook: String, public: Boolean
    ): Boolean {
        val current = _state.value as? ProfileState.Loaded ?: return false
        if (_profileSaving.value) return false
        // Eski Instagram alanı korunur; yalnızca sosyal bağlantılar yazılırken temizlenir
        val details = ProfileDetails.create(bio, city, interests, current.profile.instagram).getOrElse {
            _message.tryEmit(it.message ?: GENERIC_ERROR)
            return false
        }
        val links = SocialLinks.create(instagram, x, tiktok, facebook).getOrElse {
            _message.tryEmit(it.message ?: GENERIC_ERROR)
            return false
        }
        val p = current.profile
        val detailsChanged = details.bio != p.bio || details.city != p.city || details.interests != p.interests
        // Sosyal bağlantılar okunamadıysa ve alanlar boşsa mevcut veriye dokunma
        val linksChanged = if (current.socialsLoaded) {
            links != (current.socials ?: SocialLinks())
        } else {
            !links.isEmpty
        }
        val publicChanged = public != current.socialsPublic
        if (!detailsChanged && !linksChanged && !publicChanged) {
            _profileSaved.tryEmit(Unit)
            return true
        }
        val detailsArg = details.takeIf { detailsChanged }
        val linksArg = links.takeIf { linksChanged }
        val publicArg = public.takeIf { publicChanged }
        _profileSaving.value = true
        viewModelScope.launch {
            try {
                val result = withTimeoutOrNull(SAVE_TIMEOUT_MS) {
                    authRepository.updateProfile(detailsArg, linksArg, publicArg)
                }
                when {
                    result == null -> {
                        // Çevrimdışı: Firestore yazmayı kuyruğa aldı, bağlanınca gönderir
                        applySaved(detailsArg, linksArg, publicArg)
                        _message.tryEmit("Bağlantı yok; bağlanınca kaydedilecek.")
                        _profileSaved.tryEmit(Unit)
                    }
                    result.isSuccess -> {
                        applySaved(detailsArg, linksArg, publicArg)
                        _message.tryEmit("Profil güncellendi.")
                        _profileSaved.tryEmit(Unit)
                    }
                    else -> _message.tryEmit("Kaydedilemedi, tekrar dene.")
                }
            } finally {
                _profileSaving.value = false
            }
        }
        return true
    }

    private fun applySaved(details: ProfileDetails?, links: SocialLinks?, public: Boolean?) {
        val current = _state.value as? ProfileState.Loaded ?: return
        var profile = current.profile
        if (details != null) {
            profile = profile.copy(bio = details.bio, city = details.city, interests = details.interests)
        }
        var next = current
        if (links != null) {
            profile = profile.copy(instagram = "")
            next = next.copy(socials = links.takeUnless { it.isEmpty }, socialsLoaded = true)
        }
        if (public != null) {
            profile = profile.copy(socialsPublic = public)
            next = next.copy(socialsPublic = public)
        }
        _state.value = next.copy(profile = profile)
    }

    // Galeriden seçilen fotoğraf (uri metni): küçült, sıkıştır, profile kaydet
    fun setPhoto(uri: String) {
        if (_photoBusy.value) return
        _photoBusy.value = true
        viewModelScope.launch {
            try {
                val encoded = photoEncoder.encodeProfilePhoto(uri)
                if (encoded == null) {
                    _message.tryEmit("Fotoğraf okunamadı, başka bir fotoğraf dene.")
                } else {
                    savePhoto(encoded, "Profil fotoğrafın güncellendi.")
                }
            } finally {
                _photoBusy.value = false
            }
        }
    }

    fun removePhoto() {
        viewModelScope.launch { savePhoto("", "Profil fotoğrafın kaldırıldı.") }
    }

    private suspend fun savePhoto(photo: String, successMessage: String) {
        authRepository.updateProfilePhoto(photo)
            .onSuccess {
                val current = _state.value
                if (current is ProfileState.Loaded) {
                    _state.value = current.copy(profile = current.profile.copy(photo = photo))
                }
                _message.tryEmit(successMessage)
            }
            .onFailure { _message.tryEmit("Fotoğraf kaydedilemedi, tekrar dene.") }
    }

    fun resendVerification() {
        viewModelScope.launch {
            authRepository.resendVerification()
                .onSuccess { _message.tryEmit("Doğrulama e-postası gönderildi.") }
                .onFailure { _message.tryEmit(it.message ?: GENERIC_ERROR) }
        }
    }

    fun refreshVerification() {
        viewModelScope.launch {
            authRepository.refreshVerification()
                .onSuccess { verified ->
                    val current = _state.value
                    if (current is ProfileState.Loaded) {
                        _state.value = current.copy(isVerified = verified)
                    }
                    if (!verified) _message.tryEmit("E-posta henüz doğrulanmamış görünüyor.")
                }
                .onFailure { _message.tryEmit(it.message ?: GENERIC_ERROR) }
        }
    }

    // Çıkıştan önce her zaman onay istenir: gönderilmemiş anı sayısını yayar (0 = hepsi bulutta)
    fun requestSignOut() {
        viewModelScope.launch {
            _signOutWarning.trySend(geoNoteRepository.unsyncedCount())
        }
    }

    fun confirmSignOut() {
        viewModelScope.launch(NonCancellable) { performSignOut() }
    }

    // Başarılıysa yerel veriler ve önbellek de temizlenir, sonra signedOut olayıyla uygulama yeniden başlar
    fun deleteAccount(password: String) {
        if (_deleting.value) return
        if (password.isBlank()) {
            _deleteError.tryEmit("Şifreni gir.")
            return
        }
        _deleting.value = true
        viewModelScope.launch {
            val result = authRepository.deleteAccount(password)
            if (result.isSuccess) {
                // Hesap gitti; yerel temizlik hata verse bile uygulama yeniden başlatılır
                try {
                    withContext(NonCancellable) { geoNoteRepository.signOut() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // yok say
                }
                _signedOut.trySend(Unit)
            } else {
                _deleteError.tryEmit(result.exceptionOrNull()?.message ?: DELETE_ERROR)
                _deleting.value = false
            }
        }
    }

    private suspend fun performSignOut() {
        geoNoteRepository.signOut()
        _signedOut.trySend(Unit)
    }

    private companion object {
        const val LOAD_ERROR = "Profil yüklenemedi. İnternet bağlantını kontrol edip tekrar dene."
        const val DELETE_ERROR = "Hesap silinemedi, biraz sonra tekrar dene."
        const val GENERIC_ERROR = "Bir hata oluştu. Tekrar dene."
        const val SAVE_TIMEOUT_MS = 10_000L
    }
}
