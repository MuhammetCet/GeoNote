package com.example.geonote.ui.discover

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.gms.maps.model.Marker
import kotlinx.coroutines.delay
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.geonote.R
import com.example.geonote.ui.common.normalMapStyle
import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.repository.PlaceSearchResult
import com.example.geonote.data.repository.SortMode
import com.example.geonote.databinding.ItemPlaceSuggestionBinding
import com.example.geonote.databinding.FragmentDiscoverBinding
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.MarkerOptions
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.min

@AndroidEntryPoint
class DiscoverFragment : Fragment(R.layout.fragment_discover), OnMapReadyCallback {

    private val viewModel: DiscoverViewModel by viewModels()

    @Inject
    lateinit var fusedLocationClient: FusedLocationProviderClient

    private var _binding: FragmentDiscoverBinding? = null
    private val binding get() = _binding!!

    private var googleMap: GoogleMap? = null
    private var mapTypeSwitcher: com.example.geonote.ui.common.MapTypeSwitcher? = null
    private lateinit var adapter: DiscoverNotesAdapter
    private lateinit var sheetBehavior: BottomSheetBehavior<View>

    // Haritadaki pinler (not id -> pin) ve seçili not
    private val markers = mutableMapOf<String, Marker>()
    private var selectedId: String? = null
    private var highlightJob: kotlinx.coroutines.Job? = null
    private var sheetPeekPx = 0
    private var placeMarker: Marker? = null

    // Başlangıç konumuna gidilmeden gelen kamera olayları yok sayılır
    private var startMoveApplied = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentDiscoverBinding.bind(view)

        startMoveApplied = false
        adapter = DiscoverNotesAdapter(
            onNoteClick = { note -> openNote(note.id) },
            onShowOnMap = { note -> showOnMap(note) }
        )
        binding.discoverList.layoutManager = LinearLayoutManager(requireContext())
        binding.discoverList.adapter = adapter

        // Yeniden oluşturmada çip seçimi ViewModel'deki sıralamayla aynı olsun
        binding.chipGroupSort.check(
            if (viewModel.sortMode == SortMode.MOST_HELPFUL) R.id.chipHelpful else R.id.chipNearest
        )
        binding.chipGroupSort.setOnCheckedStateChangeListener { _, checkedIds ->
            when (checkedIds.firstOrNull()) {
                R.id.chipNearest -> viewModel.setSortMode(SortMode.NEAREST)
                R.id.chipHelpful -> viewModel.setSortMode(SortMode.MOST_HELPFUL)
            }
        }

        mapTypeSwitcher = com.example.geonote.ui.common.MapTypeSwitcher(
            button = binding.buttonMapType,
            preview = binding.imgMapTypePreview,
            label = binding.txtMapTypeLabel,
            overlayHost = binding.discoverRoot as android.view.ViewGroup,
            mapView = binding.discoverMap,
            getMap = { googleMap },
            requestToggle = { viewModel.toggleMapType() }
        )
        binding.btnDiscoverRetry.setOnClickListener { viewModel.retry() }
        observeMapType()
        setupSheet()
        setupSearch()
        observeState()
        viewModel.refreshOnReturn()

        val mapFragment = childFragmentManager.findFragmentById(R.id.discoverMap) as SupportMapFragment?
        mapFragment?.getMapAsync(this)
    }

    override fun onMapReady(map: GoogleMap) {
        if (_binding == null) return
        googleMap = map
        // Yumuşak harita stili (yalnız görsel)
        applyMapType(map, viewModel.mapType.value)
        map.uiSettings.isZoomControlsEnabled = true
        updateMapPadding()

        // Pine dokununca listede o kartı bul ve kısaca vurgula (bilgi penceresi yine açılır)
        map.setOnMarkerClickListener { marker ->
            (marker.tag as? String)?.let { onMarkerSelected(it) }
            false
        }
        map.setOnMapClickListener { selectNote(null) }

        map.setOnInfoWindowClickListener { marker ->
            (marker.tag as? String)?.let { openNote(it) }
        }

        // Kamera durunca görünen alanın yarıçapıyla not iste (en fazla 50 km)
        map.setOnCameraIdleListener {
            val region = map.projection.visibleRegion
            val center = map.cameraPosition.target
            val corner = region.farLeft
            val results = FloatArray(1)
            android.location.Location.distanceBetween(
                center.latitude, center.longitude, corner.latitude, corner.longitude, results
            )
            // Merkezden köşeye uzaklık = köşegenin yarısı
            viewModel.onCameraSettled(center.latitude, center.longitude, map.cameraPosition.zoom)
            val radius = min(results[0].toDouble(), MAX_RADIUS_METERS)
            if (!startMoveApplied || radius <= 0.0) return@setOnCameraIdleListener
            viewModel.onAreaChanged(center.latitude, center.longitude, radius)
        }

        // Görünüm yeniden oluştuysa mevcut sonuçların pinlerini çiz
        (viewModel.state.value as? DiscoverState.Loaded)?.let { drawMarkers(it.notes) }
        refreshPlaceMarker()

        // Daha önce bakılan alan varsa oraya dön; başlangıç konumu yalnız ilk açılışta
        val saved = viewModel.lastCamera
        if (saved != null) {
            startMoveApplied = true
            map.moveCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(saved.lat, saved.lng), saved.zoom)
            )
        } else {
            moveToStartLocation(map)
        }
    }

    // İzin varsa son konuma, yoksa İstanbul'a git. Burada izin istenmez.
    @SuppressLint("MissingPermission")
    private fun moveToStartLocation(map: GoogleMap) {
        if (!hasLocationPermission()) {
            moveStart(map, LatLng(DEFAULT_LAT, DEFAULT_LNG))
            return
        }
        map.isMyLocationEnabled = true
        fusedLocationClient.lastLocation
            .addOnSuccessListener { location ->
                if (_binding == null) return@addOnSuccessListener
                val target = if (location != null) LatLng(location.latitude, location.longitude)
                else LatLng(DEFAULT_LAT, DEFAULT_LNG)
                moveStart(map, target)
            }
            .addOnFailureListener {
                if (_binding == null) return@addOnFailureListener
                moveStart(map, LatLng(DEFAULT_LAT, DEFAULT_LNG))
            }
    }

    private fun moveStart(map: GoogleMap, target: LatLng) {
        startMoveApplied = true
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(target, DEFAULT_ZOOM))
    }

    private fun observeState() {
        val owner = viewLifecycleOwner
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect { render(it) } }
                launch {
                    viewModel.searching.collect { busy ->
                        updateProgress()
                        updateClearButton()
                    }
                }
                launch {
                    combine(viewModel.suggestions, viewModel.noResults) { list, none -> list to none }
                        .collect { (list, none) -> renderSuggestions(list, none) }
                }
                launch {
                    viewModel.suggestionsLoading.collect { loading ->
                        suggestionsLoadingNow = loading
                        updateProgress()
                    }
                }
                launch {
                    viewModel.selectedPlace.collect {
                        renderPlaceCard(it)
                        refreshPlaceMarker()
                        render(viewModel.state.value)
                    }
                }
                launch {
                    viewModel.moveCamera.collect { target ->
                        selectNote(null)
                        googleMap?.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(LatLng(target.lat, target.lng), target.zoom)
                        )
                    }
                }
                launch {
                    viewModel.message.collect {
                        Toast.makeText(requireContext(), it, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun setupSheet() {
        val sheet = binding.discoverSheet
        sheetBehavior = BottomSheetBehavior.from(sheet)
        sheetBehavior.isHideable = false
        sheetBehavior.isFitToContents = true
        sheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED
        // Sayfa yüksekliği: arama çubuğu görünür kalsın; tepe ~%45 ekran
        binding.discoverRoot.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val rootHeight = bottom - top
            if (rootHeight <= 0) return@addOnLayoutChangeListener
            val searchBottom = binding.searchBar.bottom + binding.searchBar.marginBottomPx()
            val sheetHeight = rootHeight - searchBottom
            if (sheet.layoutParams.height != sheetHeight) {
                sheet.layoutParams = sheet.layoutParams.apply { height = sheetHeight }
            }
            val peek = (rootHeight * PEEK_FRACTION).toInt()
            if (peek != sheetPeekPx) {
                sheetPeekPx = peek
                sheetBehavior.peekHeight = peek
                updateMapPadding()
            }
        }
    }


    // Harita türünü uygula: normal = yumuşak stil, uydu = hibrit (stil uygulanmaz)
    private fun applyMapType(map: GoogleMap, type: com.example.geonote.data.repository.MapType) {
        if (type == com.example.geonote.data.repository.MapType.HYBRID) {
            map.setMapStyle(null)
            map.mapType = GoogleMap.MAP_TYPE_HYBRID
        } else {
            map.mapType = GoogleMap.MAP_TYPE_NORMAL
            map.setMapStyle(requireContext().normalMapStyle())
        }
    }

    private fun observeMapType() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.mapType.collect { type ->
                googleMap?.let { applyMapType(it, type) }
                mapTypeSwitcher?.onTypeChanged(type)
            }
        }
    }

    private fun View.marginBottomPx(): Int = ((layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)

    // Google logosu ve kontroller arama çubuğunun/sayfanın arkasında kalmasın
    private fun updateMapPadding() {
        val map = googleMap ?: return
        if (_binding == null) return
        val top = binding.searchBar.bottom + 8
        map.setPadding(0, top, 0, sheetPeekPx)
    }

    private fun setupSearch() {
        binding.editSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard()
                val first = viewModel.suggestions.value.firstOrNull()
                if (first != null) selectSuggestion(first)
                else viewModel.search(binding.editSearch.text?.toString().orEmpty())
                true
            } else false
        }
        binding.editSearch.doAfterTextChanged {
            updateClearButton()
            val text = it?.toString().orEmpty()
            if (text.isBlank()) viewModel.clearSearch()
            viewModel.onQueryChanged(text)
        }
        binding.btnClearSearch.setOnClickListener {
            binding.editSearch.text?.clear()
            viewModel.clearSearch()
        }
        binding.btnWriteHere.setOnClickListener { writeHere() }
    }

    private fun selectSuggestion(place: PlaceSearchResult) {
        hideKeyboard()
        binding.editSearch.setText(place.name)
        viewModel.selectPlace(place)
    }

    private var suggestionsLoadingNow = false

    private fun updateProgress() {
        if (_binding == null) return
        val busy = viewModel.searching.value || suggestionsLoadingNow
        binding.progressSearch.visibility = if (busy) View.VISIBLE else View.GONE
        updateClearButton()
    }

    private fun renderSuggestions(list: List<PlaceSearchResult>, noResults: Boolean) {
        if (_binding == null) return
        val card = binding.suggestionCard
        card.removeAllViews()
        if (list.isEmpty()) {
            if (noResults) {
                val row = ItemPlaceSuggestionBinding.inflate(layoutInflater, card, false)
                row.txtSuggestionName.text = "Sonuç bulunamadı."
                row.txtSuggestionName.setTextColor(requireContext().getColor(R.color.soluk))
                row.root.isClickable = false
                row.root.background = null
                card.addView(row.root)
                card.visibility = View.VISIBLE
            } else {
                card.visibility = View.GONE
            }
            return
        }
        for (place in list.take(5)) {
            val row = ItemPlaceSuggestionBinding.inflate(layoutInflater, card, false)
            row.txtSuggestionName.text = place.name
            row.root.setOnClickListener { selectSuggestion(place) }
            card.addView(row.root)
        }
        card.visibility = View.VISIBLE
    }

    private fun renderPlaceCard(place: PlaceSearchResult?) {
        if (_binding == null) return
        binding.placeCard.visibility = if (place != null) View.VISIBLE else View.GONE
        binding.txtPlaceName.text = place?.name.orEmpty()
    }

    // Seçilen yerin işaretçisi (okyanus tonu); map.clear() sonrası yeniden çizilir
    private fun refreshPlaceMarker() {
        placeMarker?.remove()
        placeMarker = null
        val map = googleMap ?: return
        val place = viewModel.selectedPlace.value ?: return
        placeMarker = map.addMarker(
            MarkerOptions()
                .position(LatLng(place.latitude, place.longitude))
                .title(place.name)
                .icon(BitmapDescriptorFactory.defaultMarker(SELECTED_MARKER_HUE))
        )
    }

    private fun writeHere() {
        val place = viewModel.selectedPlace.value ?: return
        val nav = findNavController()
        if (nav.currentDestination?.id != R.id.discoverFragment) return // çift dokunma koruması
        nav.navigate(
            DiscoverFragmentDirections.discoverToNoteDetail(
                latitude = place.latitude.toFloat(), longitude = place.longitude.toFloat()
            )
        )
    }

    private fun updateClearButton() {
        if (_binding == null) return
        val hasText = !binding.editSearch.text.isNullOrEmpty()
        binding.btnClearSearch.visibility =
            if (hasText && !viewModel.searching.value && !suggestionsLoadingNow) View.VISIBLE else View.GONE
    }

    private fun hideKeyboard() {
        val imm = requireContext().getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(binding.editSearch.windowToken, 0)
        binding.editSearch.clearFocus()
    }

    private fun render(state: DiscoverState) {
        binding.progressDiscover.visibility = if (state is DiscoverState.Loading) View.VISIBLE else View.GONE
        when (state) {
            is DiscoverState.Loaded -> {
                binding.discoverEmptyBlock.visibility = View.GONE
                binding.txtSheetTitle.text = "Bu bölgede ${state.notes.size} anı"
                binding.txtSheetSubtitle.text = SUBTITLE
                adapter.submitList(state.notes.map { PublicNoteItem(it, state.distances[it.id]) })
                drawMarkers(state.notes)
            }
            is DiscoverState.Empty -> {
                adapter.submitList(emptyList())
                clearMarkers()
                binding.txtSheetTitle.text = "Bu bölgede 0 anı"
                binding.txtSheetSubtitle.text = SUBTITLE
                val place = viewModel.selectedPlace.value
                if (place != null) {
                    binding.txtDiscoverEmpty.text = "“${place.name}” çevresinde henüz anı yok"
                    binding.txtDiscoverEmptyHint.text = "İlk anıyı sen yaz! ✍️"
                } else {
                    binding.txtDiscoverEmpty.text = "Bu bölgede henüz anı yok 🧭"
                    binding.txtDiscoverEmptyHint.text = "Haritayı uzaklaştır ya da başka bir yer ara."
                }
                binding.txtDiscoverEmptyHint.visibility = View.VISIBLE
                binding.btnDiscoverRetry.visibility = View.GONE
                binding.discoverEmptyBlock.visibility = View.VISIBLE
            }
            is DiscoverState.Error -> {
                adapter.submitList(emptyList())
                clearMarkers()
                binding.txtSheetTitle.text = DEFAULT_TITLE
                binding.txtSheetSubtitle.text = SUBTITLE
                binding.txtDiscoverEmpty.text = state.message
                binding.txtDiscoverEmptyHint.visibility = View.GONE
                binding.btnDiscoverRetry.visibility = View.VISIBLE
                binding.discoverEmptyBlock.visibility = View.VISIBLE
            }
            is DiscoverState.Loading -> {
                binding.discoverEmptyBlock.visibility = View.GONE
                binding.txtSheetSubtitle.text = "Yükleniyor…"
            }
            is DiscoverState.Idle -> {
                binding.discoverEmptyBlock.visibility = View.GONE
            }
        }
    }

    private fun clearMarkers() {
        googleMap?.clear()
        markers.clear()
        placeMarker = null
        refreshPlaceMarker()
    }

    private fun drawMarkers(notes: List<PublicNote>) {
        val map = googleMap ?: return
        // Aynı not kümesiyse pinleri yeniden çizme (açık bilgi penceresi kapanmasın)
        if (markers.keys == notes.map { it.id }.toSet()) {
            refreshMarkerColors()
            return
        }
        map.clear()
        markers.clear()
        placeMarker = null
        refreshPlaceMarker()
        for (note in notes) {
            val marker = map.addMarker(
                MarkerOptions()
                    .position(LatLng(note.latitude, note.longitude))
                    .title(note.title.ifBlank { "(Başlıksız anı)" })
                    .snippet(note.ownerName)
                    .icon(BitmapDescriptorFactory.defaultMarker(hueFor(note.id)))
            ) ?: continue
            marker.tag = note.id
            markers[note.id] = marker
        }
        selectedId?.let { markers[it]?.showInfoWindow() }
    }

    private fun hueFor(id: String) = if (id == selectedId) SELECTED_MARKER_HUE else MARKER_HUE

    private fun refreshMarkerColors() {
        markers.forEach { (id, marker) ->
            marker.setIcon(BitmapDescriptorFactory.defaultMarker(hueFor(id)))
        }
    }

    private fun selectNote(id: String?) {
        selectedId = id
        refreshMarkerColors()
    }

    // Pine dokunuldu: listede kartı bul, kısa süre vurgula
    private fun onMarkerSelected(noteId: String) {
        selectNote(noteId)
        val position = adapter.positionOf(noteId)
        if (position >= 0) {
            (binding.discoverList.layoutManager as? LinearLayoutManager)
                ?.scrollToPositionWithOffset(position, 0)
        }
        adapter.setHighlight(noteId)
        highlightJob?.cancel()
        highlightJob = viewLifecycleOwner.lifecycleScope.launch {
            delay(HIGHLIGHT_MILLIS)
            adapter.setHighlight(null)
        }
    }

    // "Haritada göster": notu merkeze al, pini seç; not sayfası açılmaz
    private fun showOnMap(note: PublicNote) {
        val map = googleMap ?: return
        sheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED
        selectNote(note.id)
        map.animateCamera(
            CameraUpdateFactory.newLatLngZoom(LatLng(note.latitude, note.longitude), NOTE_ZOOM),
            object : GoogleMap.CancelableCallback {
                override fun onFinish() {
                    markers[note.id]?.showInfoWindow()
                }
                override fun onCancel() {}
            }
        )
        markers[note.id]?.showInfoWindow()
    }

    private fun openNote(noteId: String) {
        val nav = findNavController()
        if (nav.currentDestination?.id != R.id.discoverFragment) return // çift dokunma koruması
        nav.navigate(DiscoverFragmentDirections.discoverToPublicNote(noteId))
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    override fun onDestroyView() {
        mapTypeSwitcher?.release()
        mapTypeSwitcher = null
        super.onDestroyView()
        highlightJob?.cancel()
        markers.clear()
        placeMarker = null
        googleMap = null
        _binding = null
    }

    companion object {
        private const val DEFAULT_LAT = 41.0082
        private const val DEFAULT_LNG = 28.9784
        private const val DEFAULT_ZOOM = 12f
        private const val MAX_RADIUS_METERS = 50_000.0
        // Gün batımı rengine yakın işaret tonu
        private const val MARKER_HUE = 15f
        private const val SELECTED_MARKER_HUE = 190f
        private const val NOTE_ZOOM = 16f
        private const val PEEK_FRACTION = 0.45
        private const val HIGHLIGHT_MILLIS = 1500L
        private const val DEFAULT_TITLE = "Bu bölgedeki anılar"
        private const val SUBTITLE = "Haritayı kaydır ya da bir yer ara"
    }
}
