package com.example.geonote.ui.notes

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.geonote.R
import com.example.geonote.data.model.NoteEntity
import com.example.geonote.databinding.FragmentMapBinding
import com.example.geonote.ui.common.normalMapStyle
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MarkerOptions
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MapFragment : Fragment(R.layout.fragment_map), OnMapReadyCallback {

    private val viewModel: NoteViewModel by viewModels()

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!

    private var googleMap: GoogleMap? = null
    private var mapTypeSwitcher: com.example.geonote.ui.common.MapTypeSwitcher? = null

    // Kamera sadece ilk yüklemede pinlere odaklansın (her güncellemede zıplamasın)
    private var isCameraPositioned = false

    // İpucu bir kez kamera kaydırılınca gizlenir ve bu görünüm boyunca geri gelmez
    private var isHintDismissed = false

    // "Konumum" katmanı için izin isteme başlatıcısı
    private val locationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            enableMyLocation()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentMapBinding.bind(view)
        isCameraPositioned = false
        isHintDismissed = false

        binding.buttonBack.setOnClickListener { findNavController().navigateUp() }
        mapTypeSwitcher = com.example.geonote.ui.common.MapTypeSwitcher(
            button = binding.buttonMapType,
            preview = binding.imgMapTypePreview,
            label = binding.txtMapTypeLabel,
            overlayHost = binding.root as android.view.ViewGroup,
            mapView = binding.mapFragment,
            getMap = { googleMap },
            requestToggle = { viewModel.toggleMapType() }
        )
        observeMapType()
        binding.fabWriteHere.setOnClickListener { openEditorAtCenter() }
        // Alt/üst boşluğu eşit tutarak haritanın görsel merkezi (işaretçi) korunur
        binding.root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateMapPadding() }

        val mapFragment = childFragmentManager.findFragmentById(R.id.mapFragment) as SupportMapFragment?
        mapFragment?.getMapAsync(this)
    }

    override fun onMapReady(map: GoogleMap) {
        // Harita hazır olduğunda view yok edilmişse hiçbir şey yapma
        if (_binding == null) return
        googleMap = map

        // Yumuşak harita stili / uydu (kayıtlı tercihe göre)
        applyMapType(map, viewModel.mapType.value)
        map.uiSettings.isZoomControlsEnabled = true
        updateMapPadding()

        // Kullanıcı haritayı ilk kaydırdığında ipucu kaybolur
        map.setOnCameraMoveStartedListener { reason ->
            if (reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) dismissHint()
        }

        // Harita üzerindeki bilgi pencerelerine tıklama dinleyicisi
        map.setOnInfoWindowClickListener { marker ->
            val noteId = marker.tag as? String
            if (!noteId.isNullOrEmpty()) {
                // Not detay ekranına git
                val action = MapFragmentDirections.mapToNoteDetail(noteId = noteId)
                if (findNavController().currentDestination?.id == R.id.mapFragment) {
                    findNavController().navigate(action)
                }
            }
        }

        // Haritada uzun basılan noktaya yeni not ekleme
        map.setOnMapLongClickListener { latLng ->
            val action = MapFragmentDirections.mapToNoteDetail(
                latitude = latLng.latitude.toFloat(),
                longitude = latLng.longitude.toFloat()
            )
            if (findNavController().currentDestination?.id == R.id.mapFragment) {
                findNavController().navigate(action)
            }
        }

        checkLocationPermission()
        observeNotes()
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

    private fun updateMapPadding() {
        val b = _binding ?: return
        val map = googleMap ?: return
        val top = b.headerCard.bottom
        val bottom = b.root.height - b.bottomArea.top + (24 * resources.displayMetrics.density).toInt()
        val pad = maxOf(top, bottom).coerceAtLeast(0)
        map.setPadding(0, pad, 0, pad)
    }

    private fun dismissHint() {
        if (isHintDismissed) return
        isHintDismissed = true
        _binding?.textHint?.animate()?.alpha(0f)?.setDuration(250)?.withEndAction {
            _binding?.textHint?.visibility = View.GONE
        }?.start()
    }

    private fun openEditorAtCenter() {
        val target = googleMap?.cameraPosition?.target ?: return
        val action = MapFragmentDirections.mapToNoteDetail(
            latitude = target.latitude.toFloat(),
            longitude = target.longitude.toFloat()
        )
        if (findNavController().currentDestination?.id == R.id.mapFragment) {
            findNavController().navigate(action)
        }
    }

    private fun observeNotes() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.noteStateVisible.collect { state ->
                when (state) {
                    is NoteState.Success -> {
                        addNoteMarkersToMap(state.noteList)
                    }
                    is NoteState.Error -> {
                        Toast.makeText(requireContext(), state.message, Toast.LENGTH_SHORT).show()
                    }
                    is NoteState.Loading -> {}
                }
            }
        }
    }

    private fun addNoteMarkersToMap(notes: List<NoteEntity>) {
        val map = googleMap ?: return
        val located = notes.count { it.latitude != 0.0 && it.longitude != 0.0 }
        binding.textCount.text =
            if (located == 0) "Henüz konumlu anın yok" else "$located anı haritada"
        map.clear() // Eski pinleri temizle

        val boundsBuilder = LatLngBounds.Builder()
        var markerCount = 0

        for (note in notes) {
            if (note.latitude != 0.0 && note.longitude != 0.0) {
                val position = LatLng(note.latitude, note.longitude)

                val marker = map.addMarker(
                    MarkerOptions()
                        .position(position)
                        .title(note.title.ifBlank { "(Başlıksız not)" })
                        .snippet(note.description)
                        .icon(BitmapDescriptorFactory.defaultMarker(MARKER_HUE))
                )

                // Pin tıklamasında notun ID'sini bulabilmek için Tag içine kaydediyoruz
                marker?.tag = note.id
                boundsBuilder.include(position)
                markerCount++
            }
        }

        if (isCameraPositioned) return

        if (markerCount == 0) return

        isCameraPositioned = true
        val cameraUpdate = if (markerCount == 1) {
            CameraUpdateFactory.newLatLngZoom(boundsBuilder.build().center, 14f)
        } else {
            val padding = resources.displayMetrics.widthPixels / 8
            CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), padding)
        }

        // newLatLngBounds harita ölçülmeden çağrılırsa hata verebilir, layout sonrası uyguluyoruz
        binding.root.post {
            if (_binding != null) googleMap?.animateCamera(cameraUpdate)
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkLocationPermission() {
        if (hasLocationPermission()) {
            enableMyLocation()
        } else {
            locationPermissionRequest.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableMyLocation() {
        if (!hasLocationPermission()) return
        googleMap?.isMyLocationEnabled = true
    }

    override fun onDestroyView() {
        mapTypeSwitcher?.release()
        mapTypeSwitcher = null
        super.onDestroyView()
        googleMap = null
        _binding = null
    }
}

// Gün batımı rengine yakın işaret tonu
private const val MARKER_HUE = 15f
