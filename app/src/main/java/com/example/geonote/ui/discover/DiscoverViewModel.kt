package com.example.geonote.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.moderation.ContentFilter
import com.example.geonote.data.moderation.Verdict
import com.example.geonote.data.repository.BlockRepository
import com.example.geonote.data.repository.DiscoverError
import com.example.geonote.data.repository.DiscoverRepository
import com.example.geonote.data.repository.PlaceNameRepository
import com.example.geonote.data.repository.PlaceSearchResult
import com.example.geonote.data.repository.SortMode
import com.example.geonote.data.repository.distanceBetweenMeters
import com.example.geonote.data.repository.sortPublicNotes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val repository: DiscoverRepository,
    private val placeNames: PlaceNameRepository,
    private val mapSettings: com.example.geonote.data.repository.MapSettingsRepository,
    private val blocks: BlockRepository
) : ViewModel() {

    val mapType: StateFlow<com.example.geonote.data.repository.MapType> = mapSettings.mapType

    fun toggleMapType() {
        mapSettings.setMapType(
            if (mapType.value == com.example.geonote.data.repository.MapType.NORMAL)
                com.example.geonote.data.repository.MapType.HYBRID
            else com.example.geonote.data.repository.MapType.NORMAL
        )
    }

    private val _state = MutableStateFlow<DiscoverState>(DiscoverState.Idle)
    val state: StateFlow<DiscoverState> = _state.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private val _moveCamera = Channel<CameraTarget>(Channel.BUFFERED)
    val moveCamera: Flow<CameraTarget> = _moveCamera.receiveAsFlow()

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val message: SharedFlow<String> = _message

    private var searchJob: Job? = null

    private val _suggestions = MutableStateFlow<List<PlaceSearchResult>>(emptyList())
    val suggestions: StateFlow<List<PlaceSearchResult>> = _suggestions.asStateFlow()

    private val _selectedPlace = MutableStateFlow<PlaceSearchResult?>(null)
    val selectedPlace: StateFlow<PlaceSearchResult?> = _selectedPlace.asStateFlow()

    private val _suggestionsLoading = MutableStateFlow(false)
    val suggestionsLoading: StateFlow<Boolean> = _suggestionsLoading.asStateFlow()

    // Bitmiş bir sorgu hiç sonuç döndürmediyse true ("Sonuç bulunamadı." satırı)
    private val _noResults = MutableStateFlow(false)
    val noResults: StateFlow<Boolean> = _noResults.asStateFlow()

    private var suggestJob: Job? = null

    private fun resetSuggestState() {
        suggestJob?.cancel()
        _suggestionsLoading.value = false
        _noResults.value = false
    }

    // Yazarken öneri: 300 ms bekle, en az 2 harf, önceki istek iptal.
    // Yeni sonuç gelene dek eski liste görünür kalır (titreme olmaz).
    fun onQueryChanged(text: String) {
        val q = text.trim()
        resetSuggestState()
        if (q.length < 2) {
            _suggestions.value = emptyList()
            return
        }
        // Seçilen yerin adı kutuya yazıldığında yeniden öneri aranmasın
        if (q == _selectedPlace.value?.name) return
        _suggestionsLoading.value = true
        suggestJob = viewModelScope.launch {
            delay(SUGGEST_DEBOUNCE_MILLIS)
            val found = placeNames.searchPlaces(q, MAX_SUGGESTIONS)
            _suggestions.value = found
            _noResults.value = found.isEmpty()
            _suggestionsLoading.value = false
        }
    }

    fun selectPlace(place: PlaceSearchResult) {
        resetSuggestState()
        _suggestions.value = emptyList()
        _selectedPlace.value = place
        _moveCamera.trySend(CameraTarget(place.latitude, place.longitude, PLACE_ZOOM, place.name))
        // Kamera animasyonunu beklemeden çevredeki notları hemen iste
        onAreaChanged(place.latitude, place.longitude, PLACE_AREA_RADIUS_METERS)
    }

    fun clearSearch() {
        resetSuggestState()
        _suggestions.value = emptyList()
        _selectedPlace.value = null
    }

    fun search(query: String) {
        val text = query.trim()
        if (text.length < 2) {
            _message.tryEmit(TOO_SHORT_MESSAGE)
            return
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searching.value = true
            try {
                val found = placeNames.searchPlaces(text, 1).firstOrNull()
                if (found != null) {
                    selectPlace(found)
                } else {
                    _message.tryEmit("\"$text\" bulunamadı.")
                }
            } finally {
                _searching.value = false
            }
        }
    }

    private var mode = SortMode.NEAREST
    val sortMode: SortMode get() = mode
    private var results: List<PublicNote> = emptyList()
    private var job: Job? = null

    // Son istenen alan (sıralama merkezi ve gereksiz istek kontrolü için)
    private var lastLat = 0.0
    private var lastLng = 0.0
    private var lastRadius = -1.0

    // Hata ekranındaki "Tekrar dene": son istenen alanı yeniden yükler
    private var failedArea: Triple<Double, Double, Double>? = null

    init {
        // Engelleme/engel kaldırma listeye ve haritaya hemen yansır (ağ isteği yok)
        viewModelScope.launch {
            kotlinx.coroutines.flow.merge(blocks.blocked, blocks.blockedBy).collect { if (results.isNotEmpty() && job?.isActive != true) publish() }
        }
    }

    fun retry() {
        val area = failedArea ?: return
        onAreaChanged(area.first, area.second, area.third)
    }

    // Keşfet'e geri dönünce: yeni paylaşılan/silinen anılar görünsün. Liste ekranda kalır; hata olursa
    // eski liste korunur. Okuma kotası için en fazla 30 saniyede bir.
    fun refreshOnReturn() {
        if (lastRadius < 0 || job?.isActive == true || clock() - loadedAt < REFRESH_MILLIS) return
        job = viewModelScope.launch {
            blocks.ensureLoaded()
            repository.notesInArea(lastLat, lastLng, lastRadius).onSuccess {
                results = it
                loadedAt = clock()
                publish()
            }
        }
    }

    private var loadedAt = 0L
    internal var clock: () -> Long = { System.currentTimeMillis() }

    fun onAreaChanged(centerLat: Double, centerLng: Double, radiusMeters: Double) {
        // Maliyet kontrolü: küçük kamera hareketinde yeniden istek yapma
        if (lastRadius >= 0 && isSmallMove(centerLat, centerLng, radiusMeters)) return

        lastLat = centerLat
        lastLng = centerLng
        lastRadius = radiusMeters

        job?.cancel() // önceki istek iptal
        _state.value = DiscoverState.Loading
        job = viewModelScope.launch {
            blocks.ensureLoaded()
            repository.notesInArea(centerLat, centerLng, radiusMeters)
                .onSuccess {
                    results = it
                    loadedAt = clock()
                    publish()
                }
                .onFailure {
                    lastRadius = -1.0 // hata sonrası aynı alan tekrar denenebilsin
                    failedArea = Triple(centerLat, centerLng, radiusMeters)
                    _state.value = DiscoverState.Error(
                        if (it is DiscoverError.NotReady) NOT_READY_MESSAGE else OFFLINE_MESSAGE
                    )
                }
        }
    }

    // Son kamera konumu: geri dönüşte/döndürmede kullanıcı baktığı alanda kalsın
    data class Camera(val lat: Double, val lng: Double, val zoom: Float)

    var lastCamera: Camera? = null
        private set

    fun onCameraSettled(lat: Double, lng: Double, zoom: Float) {
        lastCamera = Camera(lat, lng, zoom)
    }

    fun setSortMode(newMode: SortMode) {
        mode = newMode
        if (_state.value is DiscoverState.Loaded) publish() // ağ isteği yok
    }

    private fun publish() {
        // İki yönlü: engellediklerim ve beni engelleyenler. Yasaklı içerik de (süzgeçten önce paylaşılmışsa) gizlenir
        val hidden = blocks.blocked.value.map { it.uid }.toSet() + blocks.blockedBy.value
        val visible = results.filter {
            it.ownerId !in hidden && ContentFilter.check(it.title, it.description, it.ownerName) != Verdict.BANNED
        }
        _state.value = if (visible.isEmpty()) {
            DiscoverState.Empty
        } else {
            val sorted = sortPublicNotes(visible, lastLat, lastLng, mode)
            DiscoverState.Loaded(
                sorted, mode,
                sorted.associate { it.id to distanceBetweenMeters(lastLat, lastLng, it.latitude, it.longitude) }
            )
        }
    }

    // Merkez yarıçapın %25'inden az kaydı ve yarıçap %25'ten az değiştiyse küçük hareket
    private fun isSmallMove(lat: Double, lng: Double, radius: Double): Boolean {
        val shift = distanceBetweenMeters(lastLat, lastLng, lat, lng)
        return shift < lastRadius * 0.25 && abs(radius - lastRadius) < lastRadius * 0.25
    }

    companion object {
        const val REFRESH_MILLIS = 30_000L
        const val PLACE_ZOOM = 15f
        const val SUGGEST_DEBOUNCE_MILLIS = 300L
        const val PLACE_AREA_RADIUS_METERS = 2000.0
        const val MAX_SUGGESTIONS = 5
        const val TOO_SHORT_MESSAGE = "En az 2 harf yaz."
        const val OFFLINE_MESSAGE = "Keşfet için internet gerekiyor."
        const val NOT_READY_MESSAGE = "Keşfet şu an hazırlanıyor, biraz sonra tekrar dene."
    }
}

data class CameraTarget(val lat: Double, val lng: Double, val zoom: Float, val name: String)
