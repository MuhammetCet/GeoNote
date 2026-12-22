package com.example.geonote.ui.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geonote.data.model.NoteEntity
import com.example.geonote.data.moderation.ContentFilter
import com.example.geonote.data.moderation.ReviewState
import com.example.geonote.data.moderation.Verdict
import com.example.geonote.data.repository.AuthRepository
import com.example.geonote.data.repository.GeoNoteRepository
import com.example.geonote.data.repository.PhotoChange
import com.example.geonote.data.repository.PhotoEncoder
import com.example.geonote.ui.discover.ShareRequest
import kotlinx.coroutines.CancellationException
import com.example.geonote.data.repository.PlaceNameRepository
import com.example.geonote.data.repository.PlaceSearchResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class NoteViewModel @Inject constructor(
    private val repository: GeoNoteRepository,
    private val authRepository: AuthRepository,
    private val placeNameRepository: PlaceNameRepository,
    private val mapSettings: com.example.geonote.data.repository.MapSettingsRepository,
    private val photoEncoder: PhotoEncoder,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    val mapType: StateFlow<com.example.geonote.data.repository.MapType> = mapSettings.mapType

    fun toggleMapType() {
        mapSettings.setMapType(
            if (mapType.value == com.example.geonote.data.repository.MapType.NORMAL)
                com.example.geonote.data.repository.MapType.HYBRID
            else com.example.geonote.data.repository.MapType.NORMAL
        )
    }

    // --- LİSTE EKRANI STATE'LERİ ---
    private val noteStateGone = MutableStateFlow<NoteState>(NoteState.Loading)
    val noteStateVisible: StateFlow<NoteState> = noteStateGone.asStateFlow()

    // --- DETAY EKRANI STATE'LERİ ---
    private val _noteDetailState = MutableStateFlow<NoteDetailState>(NoteDetailState.Loading)
    val noteDetailState: StateFlow<NoteDetailState> = _noteDetailState.asStateFlow()

    // Kaydetme reddedilirse (ör. e-posta doğrulanmamış) fragment'ın toast göstermesi için
    private val _saveError = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val saveError: SharedFlow<String> = _saveError

    // Herkese açık kayıt konumsuz denendiğinde ekranın izin diyaloğunu göstermesi için (tek seferlik)
    private val _askLocationConsent = Channel<Unit>(Channel.BUFFERED)
    val askLocationConsent: Flow<Unit> = _askLocationConsent.receiveAsFlow()

    // Yer arama (konumu değiştir): yazdıkça 350 ms bekleyip öneri listesi üretir
    private val _placeSuggestions = MutableStateFlow<List<PlaceSearchResult>>(emptyList())
    val placeSuggestions: StateFlow<List<PlaceSearchResult>> = _placeSuggestions.asStateFlow()
    private val _placeSearching = MutableStateFlow(false)
    val placeSearching: StateFlow<Boolean> = _placeSearching.asStateFlow()
    private var placeSearchJob: Job? = null

    fun searchPlaces(query: String) {
        placeSearchJob?.cancel()
        val q = query.trim()
        if (q.length < 2) {
            _placeSuggestions.value = emptyList()
            _placeSearching.value = false
            return
        }
        _placeSearching.value = true
        placeSearchJob = viewModelScope.launch {
            delay(PLACE_SEARCH_DEBOUNCE_MS)
            val results = placeNameRepository.searchPlaces(q, 6)
            _placeSuggestions.value = results
            _placeSearching.value = false
        }
    }

    fun clearPlaceSearch() = searchPlaces("")

    // Fragment AuthRepository'ye dokunmasın diye buradan açıyoruz
    val isEmailVerified: Boolean
        get() = authRepository.isEmailVerified

    // Konumun yakınındaki yer adı araması (ör. "Galata Kulesi, Beyoğlu, İstanbul")
    private val _placeLookup = MutableStateFlow<PlaceLookup>(PlaceLookup.Idle)
    val placeLookup: StateFlow<PlaceLookup> = _placeLookup.asStateFlow()
    private var placeLookupJob: Job? = null
    private var lastLookup: Pair<Double, Double>? = null

    // Konum her değiştiğinde çağrılır: önceki aramayı iptal edip yenisini başlatır.
    // Aynı konum için sonuç zaten bulunduysa ya da arama sürüyorsa tekrar aramaz;
    // "bulunamadı" ise tekrar dener (kullanıcı konum satırına dokununca).
    fun onLocationChanged(latitude: Double, longitude: Double) {
        if (latitude == 0.0 && longitude == 0.0) {
            placeLookupJob?.cancel(); lastLookup = null; _placeLookup.value = PlaceLookup.Idle
            return
        }
        val key = latitude to longitude
        if (key == lastLookup && _placeLookup.value != PlaceLookup.NotFound) return
        lastLookup = key
        placeLookupJob?.cancel()
        _placeLookup.value = PlaceLookup.Loading
        placeLookupJob = viewModelScope.launch {
            val name = placeNameRepository.placeName(latitude, longitude)
            _placeLookup.value = if (name != null) PlaceLookup.Found(name) else PlaceLookup.NotFound
        }
    }

    // Yer aramasından seçilen konum: seçilen ad doğrudan gösterilir (ters geocode yapılmaz)
    fun onPlacePicked(result: PlaceSearchResult) {
        placeLookupJob?.cancel()
        lastLookup = result.latitude to result.longitude
        _placeLookup.value = PlaceLookup.Found(result.name)
    }

    // Anlık konum: SavedStateHandle'da durur, ekran döndürülünce elle seçilen yer kaybolmaz
    private val handle = savedStateHandle
    var currentLatitude: Double
        get() = handle.get<Double>(KEY_LAT) ?: 0.0
        private set(v) { handle[KEY_LAT] = v }
    var currentLongitude: Double
        get() = handle.get<Double>(KEY_LNG) ?: 0.0
        private set(v) { handle[KEY_LNG] = v }
    // Kullanıcı yer aramasından konum seçti: geç gelen otomatik konum üstüne yazmasın
    var locationPickedManually: Boolean
        get() = handle.get<Boolean>(KEY_MANUAL) ?: false
        private set(v) { handle[KEY_MANUAL] = v }
    val hasLocation: Boolean get() = currentLatitude != 0.0 || currentLongitude != 0.0

    fun setLocation(latitude: Double, longitude: Double, manual: Boolean = false) {
        currentLatitude = latitude
        currentLongitude = longitude
        if (manual) locationPickedManually = true
    }

    // --- Kapak fotoğrafı ---
    // Kaydedilmemiş seçim yalnız bellekte durur: ekran dönünce korunur, vazgeçilince iz kalmaz
    private val _photo = MutableStateFlow<PhotoState>(PhotoState.Empty)
    val photo: StateFlow<PhotoState> = _photo.asStateFlow()
    private var photoChange: PhotoChange = PhotoChange.Keep
    private var photoJob: Job? = null
    private var encodingPhoto = false
    // Kodlama sürerken geri dönülecek görünüm
    private var restingPhoto: PhotoState = PhotoState.Empty

    // Yalnız KAYITLI hâli herkese açık olan anı paylaşılabilir
    private val _canShare = MutableStateFlow(false)
    val canShare: StateFlow<Boolean> = _canShare.asStateFlow()

    fun pickPhoto(uri: String) {
        photoJob?.cancel()
        val previous = if (encodingPhoto) restingPhoto else _photo.value
        restingPhoto = previous
        encodingPhoto = true
        _photo.value = PhotoState.Loading
        photoJob = viewModelScope.launch {
            val cover = photoEncoder.encodeCover(uri)
            encodingPhoto = false
            if (cover == null) {
                _photo.value = previous
                _saveError.tryEmit(PHOTO_UNREADABLE)
            } else {
                photoChange = PhotoChange.Replace(cover.full, cover.thumb)
                _photo.value = PhotoState.Shown(cover.full, cover.thumb)
            }
        }
    }

    fun removePhoto() {
        photoJob?.cancel()
        encodingPhoto = false
        photoChange = if (loadedNote?.thumb.isNullOrEmpty()) PhotoChange.Keep else PhotoChange.Remove
        _photo.value = PhotoState.Empty
    }

    private fun showSavedPhoto(note: NoteEntity) {
        if (note.thumb.isEmpty()) return
        _photo.value = PhotoState.Shown(null, note.thumb)
        photoJob = viewModelScope.launch {
            val full = repository.loadCover(note.id) ?: return@launch
            _photo.value = PhotoState.Shown(full, note.thumb)
        }
    }

    // Paylaşılacak içerik: ekrandaki değil kayıtlı hâl; özel anı için her zaman null
    suspend fun shareRequest(): ShareRequest? {
        val note = loadedNote?.takeIf { it.isPublic } ?: return null
        val author = try {
            authRepository.myDisplayName()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val place = if (note.latitude == 0.0 && note.longitude == 0.0) null else try {
            placeNameRepository.placeName(note.latitude, note.longitude)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val photo = if (note.thumb.isEmpty()) null else repository.loadCover(note.id)
        return ShareRequest(note.title, place, note.description, author.orEmpty(), photo)
    }

    // Düzenleme modunda yüklenen not (kaydederken orijinal zaman damgasını korumak için)
    private var loadedNote: NoteEntity? = null

    // NoteEntity içindeki ID String (UUID) olduğu için String? yapıyoruz
    private var currentNoteId: String? = null

    // Kabul edilmiş bir kayıt var mı (çift dokunuşta yinelenen not oluşmasın)
    private var saving = false

    init {
        fetchNotes()

        // Navigation Graph'tan gelen noteId (String)
        val noteIdArg = savedStateHandle.get<String>("noteId")

        if (!noteIdArg.isNullOrEmpty() && noteIdArg != "-1") {
            currentNoteId = noteIdArg
            fetchNoteById(noteIdArg)
        } else {
            currentNoteId = null
            _noteDetailState.value = NoteDetailState.Empty
        }
    }

    private var notesJob: kotlinx.coroutines.Job? = null

    // Günlük yüklenemediyse "Tekrar dene": eski dinlemeyi bırakıp listeyi yeniden okur
    fun retryNotes() = fetchNotes()

    private fun fetchNotes() {
        notesJob?.cancel()
        notesJob = viewModelScope.launch {
            try {
                repository.getAllNotes().collect { notesList ->
                    noteStateGone.value = NoteState.Success(notesList)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                noteStateGone.value = NoteState.Error(e.localizedMessage ?: "Bilinmeyen bir hata oluştu.")
            }
        }
    }

    private fun fetchNoteById(noteId: String) {
        viewModelScope.launch {
            _noteDetailState.value = NoteDetailState.Loading
            val note = repository.getNoteById(noteId)
            if (note != null) {
                loadedNote = note
                _canShare.value = note.isPublic
                showSavedPhoto(note)
                _noteDetailState.value = NoteDetailState.Success(note)
            } else {
                _noteDetailState.value = NoteDetailState.Error("Anı bulunamadı.")
            }
        }
    }

    // --- KAYDETME İŞLEMİ ---
    // true: kabul edildi, kayıt başladı. false: reddedildi, sebep saveError ile iletilir.
    fun saveNote(
        title: String,
        description: String,
        latitude: Double = 0.0,
        longitude: Double = 0.0,
        isPublic: Boolean = false
    ): Boolean {
        val title = title.trim()
        if (isPublic && title.isEmpty()) {
            _saveError.tryEmit("Herkese açık anıların bir başlığı olmalı. Başlıksız anıyı yalnızca kendine (Sadece ben) kaydedebilirsin.")
            return false
        }
        if (isPublic && title.count { it.isLetter() } < 5) {
            _saveError.tryEmit("Başlık en az 5 harf olmalı.")
            return false
        }
        if (title.length > 60) {
            _saveError.tryEmit("Başlık en fazla 60 karakter olabilir.")
            return false
        }
        if (isPublic && ContentFilter.check(title, description) == Verdict.BANNED) {
            _saveError.tryEmit("Uygunsuz ifade var; bu anı herkese açık paylaşılamaz.")
            return false
        }
        if (isPublic && !authRepository.isEmailVerified) {
            _saveError.tryEmit("Herkese açık paylaşmak için önce e-postanı doğrula (Profil sekmesi).")
            return false
        }
        if (isPublic && latitude == 0.0 && longitude == 0.0) {
            // Mesaj yerine konum izni sorulur; kullanıcı kabul ederse konum alınır
            _askLocationConsent.trySend(Unit)
            return false
        }
        if (authRepository.currentUserId == null) {
            _saveError.tryEmit(SESSION_ENDED)
            return false
        }
        if (saving) return false // çift dokunuş: ikinci kayıt yok sayılır
        if (encodingPhoto) {
            _saveError.tryEmit("Fotoğraf hazırlanıyor, birazdan tekrar dene.")
            return false
        }
        val existing = loadedNote
        val noteToSave = if (existing != null && existing.id == currentNoteId) {
            // Düzenleme: orijinal zaman damgası korunur
            val sameText = title == existing.title && description == existing.description
            existing.copy(
                // Metin değiştiyse eski onay geçmez; kaldırılmış anı yeniden onaya gider
                review = if (sameText || existing.review == ReviewState.REJECTED) existing.review else ReviewState.NONE,
                title = title,
                description = description,
                latitude = latitude,
                longitude = longitude,
                isPublic = isPublic
            )
        } else {
            NoteEntity(
                id = currentNoteId ?: UUID.randomUUID().toString(),
                title = title,
                description = description,
                latitude = latitude,
                longitude = longitude,
                isPublic = isPublic
            )
        }
        // Detay ekranı kaydettikten hemen sonra kapanıyor (popBackStack) ve viewModelScope iptal
        // ediliyor. NonCancellable sayesinde Room kaydı + Firebase denemesi yarıda kalmaz.
        saving = true // ekran kapandığı için bu ViewModel'de bir daha sıfırlanmaz
        viewModelScope.launch(NonCancellable) {
            // Oturum yukarıda doğrulandı; yine de yazma reddedilirse (nadir yarış) sessiz kalma
            repository.insertNote(noteToSave, photoChange).onFailure { _saveError.tryEmit(SESSION_ENDED) }
        }
        return true
    }

    // Kaydedilen herkese açık anı önce yöneticinin onayına mı düşecek? (kullanıcıya bilgi vermek için)
    fun needsReview(title: String, description: String, isPublic: Boolean): Boolean {
        if (!isPublic) return false
        val old = loadedNote
        if (old?.review == ReviewState.REJECTED) return true
        if (old?.review == ReviewState.APPROVED && old.title == title && old.description == description) return false
        return ContentFilter.check(title, description) == Verdict.SUSPICIOUS
    }

    // Geri tuşunda "Değişiklikler kaydedilsin mi?" sorusu için: ekrandaki değerler kayıtlı
    // nottan (yeni notta boş halden) farklı mı? Kayıtta yapıldığı gibi metinler kırpılarak karşılaştırılır.
    fun hasUnsavedChanges(
        title: String,
        description: String,
        isPublic: Boolean,
        latitude: Double,
        longitude: Double
    ): Boolean {
        if (encodingPhoto || photoChange != PhotoChange.Keep) return true
        val existing = loadedNote
        if (existing == null || existing.id != currentNoteId) {
            // Yeni not: otomatik alınan konum tek başına "değişiklik" sayılmaz
            return title.isNotBlank() || description.isNotBlank() || isPublic
        }
        return title.trim() != existing.title.trim() ||
            description.trim() != existing.description.trim() ||
            isPublic != existing.isPublic ||
            latitude != existing.latitude ||
            longitude != existing.longitude
    }

    // Internetsiz/hatalı kalan (isSynced = false) notları Firebase'e gönderir
    // Son senkron 60 sn'den yeni ise tekrar başlatmaz (listeye her dönüşte tüm notları indirmesin)
    fun syncNotes() {
        val now = clock()
        if (lastSyncStartMs >= 0 && now - lastSyncStartMs < SYNC_MIN_INTERVAL_MS) return
        lastSyncStartMs = now
        viewModelScope.launch {
            repository.syncUsyncedNotes()
        }
    }

    fun deleteNote(deletingNote: NoteEntity) {
        viewModelScope.launch {
            repository.deleteNote(deletingNote)
        }
    }

    companion object {
        const val SYNC_MIN_INTERVAL_MS = 60_000L
        const val PLACE_SEARCH_DEBOUNCE_MS = 350L
        const val PHOTO_UNREADABLE = "Fotoğraf okunamadı. Başka bir fotoğraf seç."
        const val SESSION_ENDED = "Oturumun sona ermiş, tekrar giriş yap."
        private const val KEY_LAT = "currentLatitude"
        private const val KEY_LNG = "currentLongitude"
        private const val KEY_MANUAL = "locationPickedManually"

        // Süreç genelinde: ViewModel yeniden oluşsa da throttle korunur. Testlerde sahtelenebilir.
        @Volatile var clock: () -> Long = { System.currentTimeMillis() }
        @Volatile var lastSyncStartMs: Long = -1L
    }

    sealed class NoteDetailState {
        object Loading : NoteDetailState()
        object Empty : NoteDetailState()
        data class Success(val note: NoteEntity) : NoteDetailState()
        data class Error(val message: String) : NoteDetailState()
    }
    fun deleteCurrentNote(onDeleted: () -> Unit) {
        viewModelScope.launch {
            currentNoteId?.let { id ->
                val noteToDelete = repository.getNoteById(id)
                if (noteToDelete != null) {
                    // Silme ekran kapansa da tamamlansın. Firebase silmesi internet yokken
                    // uzun sürebileceği için UI'ı onu beklemeden bilgilendiriyoruz;
                    // liste Room Flow'u üzerinden zaten güncellenir.
                    viewModelScope.launch(NonCancellable) {
                        repository.deleteNote(noteToDelete)
                    }
                    onDeleted() // Silme başlatılınca UI tarafına haber veriyoruz
                }
            }
        }
    }
}

// Yer adı aramasının ekranda gösterilecek durumları
sealed class PlaceLookup {
    object Idle : PlaceLookup()
    object Loading : PlaceLookup()
    data class Found(val name: String) : PlaceLookup()
    object NotFound : PlaceLookup()
}

// Detaydaki fotoğraf alanı. full == null: tam fotoğraf yok/iniyor, küçük hâli gösterilir
sealed class PhotoState {
    object Empty : PhotoState()
    object Loading : PhotoState()
    class Shown(val full: ByteArray?, val thumb: String) : PhotoState()
}
