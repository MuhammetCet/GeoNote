package com.example.geonote.ui.discover

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.repository.AuthRepository
import com.example.geonote.data.repository.BlockRepository
import com.example.geonote.data.repository.DiscoverError
import com.example.geonote.data.repository.DiscoverRepository
import com.example.geonote.data.repository.PlaceNameRepository
import com.example.geonote.data.repository.Vote
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PublicNoteViewModel @Inject constructor(
    private val discoverRepository: DiscoverRepository,
    private val authRepository: AuthRepository,
    private val placeNameRepository: PlaceNameRepository,
    private val blocks: BlockRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val noteId: String = savedStateHandle.get<String>("noteId").orEmpty()

    private val _state = MutableStateFlow<PublicNoteState>(PublicNoteState.Loading)
    val state: StateFlow<PublicNoteState> = _state.asStateFlow()

    // Konum hapı metni: önce "bulunuyor", sonra yer adı; bulunamazsa koordinat
    private val _locationLabel = MutableStateFlow(LOCATING)
    val locationLabel: StateFlow<String> = _locationLabel.asStateFlow()

    // Tam kapak fotoğrafı; yoksa/okunamazsa null (alan gizli kalır)
    private val _photo = MutableStateFlow<ByteArray?>(null)
    val photo: StateFlow<ByteArray?> = _photo.asStateFlow()

    // Paylaşımda yalnız yer adı kullanılır, koordinat asla
    private var placeName: String? = null

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val message: SharedFlow<String> = _message.asSharedFlow()

    // Yazar engellendi: ekran kapanır (değer = yazarın adı)
    private val _authorBlocked = Channel<String>(Channel.BUFFERED)
    val authorBlocked: Flow<String> = _authorBlocked.receiveAsFlow()
    private var blockInFlight = false

    // İstek sürerken gelen dokunuşlar yok sayılır
    private var voteInFlight = false
    private var reportInFlight = false

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            discoverRepository.getNote(noteId)
                .onSuccess { note ->
                    val isMine = note.ownerId == authRepository.currentUserId
                    // Oy okunamazsa (çevrimdışı) NONE varsayılmaz: anı salt okunur gösterilir, oy/şikâyet kapalı
                    val vote = discoverRepository.myVote(noteId).getOrNull()
                    val offline = vote == null
                    _state.value = PublicNoteState.Loaded(
                        note = note,
                        isMine = isMine,
                        helpfulByMe = vote == Vote.HELPFUL,
                        unhelpfulByMe = vote == Vote.UNHELPFUL,
                        canInteract = !offline && authRepository.isEmailVerified && !isMine,
                        offline = offline
                    )
                    if (offline && !isMine) _message.tryEmit(OFFLINE_MESSAGE)
                    resolveLocation(note.latitude, note.longitude)
                    if (note.thumb.isNotEmpty()) launch { _photo.value = discoverRepository.cover(noteId) }
                }
                .onFailure { _state.value = PublicNoteState.Error(it.message ?: LOAD_ERROR) }
        }
    }

    private fun resolveLocation(latitude: Double, longitude: Double) {
        viewModelScope.launch {
            val name = try {
                placeNameRepository.placeName(latitude, longitude)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            placeName = name?.takeIf { it.isNotBlank() }
            _locationLabel.value = if (name.isNullOrBlank()) {
                String.format(java.util.Locale.US, "📍 %.5f, %.5f", latitude, longitude)
            } else {
                "📍 $name"
            }
        }
    }

    // Özel anı hiçbir zaman paylaşılmaz
    fun shareRequest(): ShareRequest? {
        val note = (_state.value as? PublicNoteState.Loaded)?.note?.takeIf { it.isPublic } ?: return null
        return ShareRequest(note.title, placeName, note.description, note.ownerName, _photo.value)
    }

    fun toggleHelpful() = toggleVote(Vote.HELPFUL)

    fun toggleUnhelpful() = toggleVote(Vote.UNHELPFUL)

    // Oylar birbirini dışlar: diğer oy varsa önce o geri alınır (ayrı batch), sonra yenisi eklenir
    private fun toggleVote(target: Vote) {
        val current = _state.value as? PublicNoteState.Loaded ?: return
        if (current.isMine) return
        if (!current.canInteract) {
            _message.tryEmit(if (current.offline) OFFLINE_MESSAGE else VERIFY_MESSAGE)
            return
        }
        if (voteInFlight) return
        voteInFlight = true

        val old = when {
            current.helpfulByMe -> Vote.HELPFUL
            current.unhelpfulByMe -> Vote.UNHELPFUL
            else -> Vote.NONE
        }
        val new = if (old == target) Vote.NONE else target
        // İyimser güncelleme: arayüz ve iki sayaç hemen değişir
        var note = current.note
        if (old == Vote.HELPFUL) note = note.copy(helpfulCount = note.helpfulCount - 1)
        if (old == Vote.UNHELPFUL) note = note.copy(unhelpfulCount = note.unhelpfulCount - 1)
        if (new == Vote.HELPFUL) note = note.copy(helpfulCount = note.helpfulCount + 1)
        if (new == Vote.UNHELPFUL) note = note.copy(unhelpfulCount = note.unhelpfulCount + 1)
        _state.value = current.copy(
            helpfulByMe = new == Vote.HELPFUL,
            unhelpfulByMe = new == Vote.UNHELPFUL,
            note = note
        )
        viewModelScope.launch {
            try {
                var removed = false
                var queued = false
                var result: Result<Unit> = Result.success(Unit)
                if (old != Vote.NONE) {
                    result = apply(old, false)
                    queued = queued || result.isQueued()
                    removed = result.isSuccess || result.isQueued()
                }
                if (removed || old == Vote.NONE) {
                    if (new != Vote.NONE) {
                        result = apply(new, true)
                        queued = queued || result.isQueued()
                    }
                }
                val ok = result.isSuccess || result.isQueued()
                if (!ok) {
                    // İlk adım geçip ikincisi düştüyse eski oyu sunucuda geri koymayı dene
                    var restoreFailed = false
                    if (removed && old != Vote.NONE) {
                        val restore = apply(old, true)
                        restoreFailed = !(restore.isSuccess || restore.isQueued())
                    }
                    _state.value = current
                    _message.tryEmit(GENERIC_ERROR)
                    // Geri koyma da düştüyse sunucudaki gerçek durumu oku; okunamazsa önceki görünüm kalır
                    if (restoreFailed) reloadFromServer(current)
                } else if (queued) {
                    // Çevrimdışı: yazma Firestore kuyruğunda; iyimser görünüm kalır
                    _message.tryEmit(QUEUED_MESSAGE)
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                voteInFlight = false
            }
        }
    }

    private suspend fun reloadFromServer(previous: PublicNoteState.Loaded) {
        val note = discoverRepository.getNote(noteId).getOrNull() ?: return
        val vote = discoverRepository.myVote(noteId).getOrNull() ?: return
        _state.value = previous.copy(
            note = note,
            helpfulByMe = vote == Vote.HELPFUL,
            unhelpfulByMe = vote == Vote.UNHELPFUL
        )
    }

    private suspend fun apply(vote: Vote, on: Boolean): Result<Unit> =
        if (vote == Vote.HELPFUL) discoverRepository.setHelpful(noteId, on)
        else discoverRepository.setUnhelpful(noteId, on)

    // Engelleme e-posta doğrulaması istemez: herkes kendini koruyabilmeli
    fun blockAuthor() {
        val current = _state.value as? PublicNoteState.Loaded ?: return
        if (current.isMine || blockInFlight) return
        blockInFlight = true
        viewModelScope.launch {
            try {
                blocks.block(current.note.ownerId, current.note.ownerName)
                    .onSuccess { _authorBlocked.trySend(current.note.ownerName) }
                    .onFailure { _message.tryEmit(BLOCK_ERROR) }
            } finally {
                blockInFlight = false
            }
        }
    }

    fun report(reason: String) = sendReport(ALREADY_REPORTED) { discoverRepository.report(noteId, reason) }

    // Anıyı değil, yazarını şikâyet eder
    fun reportAuthor(reason: String) =
        sendReport(USER_ALREADY_REPORTED) { discoverRepository.reportUser(it.ownerId, reason) }

    private fun sendReport(alreadyMessage: String, send: suspend (PublicNote) -> Result<Unit>) {
        val current = _state.value as? PublicNoteState.Loaded ?: return
        if (current.isMine) return
        if (!current.canInteract) {
            _message.tryEmit(if (current.offline) OFFLINE_MESSAGE else VERIFY_MESSAGE)
            return
        }
        if (reportInFlight) return
        reportInFlight = true
        viewModelScope.launch {
            try {
                val result = send(current.note)
                when {
                    result.exceptionOrNull() is DiscoverError.AlreadyReported -> _message.tryEmit(alreadyMessage)
                    result.isSuccess -> _message.tryEmit("Şikayetin alındı, teşekkürler.")
                    result.isQueued() -> _message.tryEmit(QUEUED_MESSAGE)
                    else -> _message.tryEmit(REPORT_ERROR)
                }
            } finally {
                reportInFlight = false
            }
        }
    }

    private fun Result<Unit>.isQueued() = exceptionOrNull() is DiscoverError.Queued

    private companion object {
        const val LOCATING = "📍 Konum bulunuyor…"
        const val QUEUED_MESSAGE = "Bağlantı yok; bağlanınca gönderilecek."
        const val OFFLINE_MESSAGE = "Çevrimdışısın; oy verilemez."
        const val VERIFY_MESSAGE = "Bunun için önce e-postanı doğrula (Profil sekmesi)."
        const val GENERIC_ERROR = "İşlem tamamlanamadı, tekrar dene."
        const val ALREADY_REPORTED = "Bu anıyı zaten bildirdin."
        const val USER_ALREADY_REPORTED = "Bu kişiyi zaten bildirdin."
        const val REPORT_ERROR = "Şikayet gönderilemedi, tekrar dene."
        const val BLOCK_ERROR = "Kullanıcı engellenemedi, tekrar dene."
        const val LOAD_ERROR = "Anı yüklenemedi. İnternet bağlantını kontrol et."
    }
}
