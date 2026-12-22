package com.example.geonote.ui.notes

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.graphics.Typeface
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.drawable.TransitionDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.doOnPreDraw
import com.example.geonote.ui.common.Motion
import com.google.android.material.transition.MaterialContainerTransform
import java.util.concurrent.TimeUnit
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import android.graphics.BitmapFactory
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import com.example.geonote.ui.discover.shareMemory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.example.geonote.R
import com.example.geonote.ui.common.normalMapStyle
import com.example.geonote.databinding.FragmentNoteDetailBinding
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class NoteDetailFragment : Fragment(R.layout.fragment_note_detail) {

    private val viewModel: NoteViewModel by viewModels()

    // noteId ("-1" = yeni not) ve haritadan seçilen opsiyonel konum
    private val args: NoteDetailFragmentArgs by navArgs()

    // Hilt ile FusedLocationClient enjeksiyonu
    @Inject
    lateinit var fusedLocationClient: FusedLocationProviderClient

    private var _binding: FragmentNoteDetailBinding? = null
    private val binding get() = _binding!!

    // Anlık konum ViewModel'de durur (ekran döndürülünce kaybolmasın)
    private val currentLatitude: Double get() = viewModel.currentLatitude
    private val currentLongitude: Double get() = viewModel.currentLongitude

    // Konum isteği ekran kapanınca iptal edilsin
    private var locationCancellationSource: CancellationTokenSource? = null

    // Konum satırına dokunulduğunda önbellek yerine taze konum istenir
    private var forceFreshLocation = false

    // Konum izni kullanıcı diyaloğundan istendi (reddedilirse ayarlara yönlendirilir)
    private var consentFlow = false
    // Konum alma sürüyor (bu sırada herkese açık anahtarı için tekrar izin sorulmaz)
    private var fetchingLocation = false
    private val locationPickedManually: Boolean get() = viewModel.locationPickedManually
    private var consentDialogShowing = false
    private var miniMap: GoogleMap? = null

    private val hasLocation: Boolean
        get() = currentLatitude != 0.0 || currentLongitude != 0.0

    private val isNewNote: Boolean
        get() = args.noteId.isEmpty() || args.noteId == "-1"

    // Fotoğraf seçici: depolama izni istemez
    private val photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.pickPhoto(uri.toString())
    }

    private fun launchPhotoPicker() = photoPicker.launch(
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    )

    private var sharing = false

    private fun setupPhotoAndShare() {
        binding.btnAddPhoto.setOnClickListener { launchPhotoPicker() }
        binding.btnChangePhoto.setOnClickListener { launchPhotoPicker() }
        binding.btnRemovePhoto.setOnClickListener { viewModel.removePhoto() }
        binding.imgCover.clipToOutline = true

        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                menuInflater.inflate(R.menu.menu_note_detail, menu)
            }

            override fun onPrepareMenu(menu: Menu) {
                menu.findItem(R.id.action_share)?.isVisible = viewModel.canShare.value
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                if (menuItem.itemId != R.id.action_share) return false
                share()
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.canShare.collect { requireActivity().invalidateOptionsMenu() } }
                viewModel.photo.collectLatest { renderPhoto(it) }
            }
        }
    }

    private suspend fun renderPhoto(state: PhotoState) {
        val b = _binding ?: return
        b.progressPhoto.isVisible = state is PhotoState.Loading
        b.btnAddPhoto.isVisible = state is PhotoState.Empty
        b.photoCard.isVisible = state is PhotoState.Shown
        if (state !is PhotoState.Shown) {
            b.imgCover.setImageDrawable(null)
            return
        }
        val bitmap = withContext(Dispatchers.Default) {
            state.full?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                ?: CoverImages.decodeThumb(state.thumb)
        }
        _binding?.imgCover?.setImageBitmap(bitmap)
    }

    private fun share() {
        if (sharing) return
        sharing = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val request = viewModel.shareRequest() ?: return@launch
                shareMemory(requireContext(), request)
            } finally {
                sharing = false
            }
        }
    }

    // İzin isteme başlatıcısı (Launcher)
    private val locationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            // İzin verildi, konumu alalım
            fetchCurrentLocation()
        } else {
            if (consentFlow) {
                consentFlow = false
                if (!shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    showOpenSettingsDialog()
                }
                declineLocation()
            } else {
                Toast.makeText(requireContext(), "Konum izni verilmedi, anı konumsuz kaydedilecek.", Toast.LENGTH_SHORT).show()
            }
            showLocationFailed("Konum izni yok.")
        }
    }

    // Cihazın konum servisi kapalıysa açılan "Konumu aç" penceresinin sonucu
    private val locationSettingsRequest = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) {
        // Kullanıcı açsa da reddetse de süre sınırlı (15 sn) konum denemesi yapılır;
        // alınamazsa "Tekrar denemek için dokun" mesajı gösterilir.
        requestFreshLocation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Günlük kartı / FAB → detay: kapsayıcı dönüşümü (geri dönüşte ters yönde)
        sharedElementEnterTransition = MaterialContainerTransform().apply {
            drawingViewId = R.id.nav_host_fragment
            duration = 400L
            scrimColor = Color.TRANSPARENT
            setAllContainerColors(ContextCompat.getColor(requireContext(), R.color.kum))
        }
    }

    // Herkese açık/özel görsel durumu (null = henüz çizilmedi)
    private var visualPublic: Boolean? = null
    private var visualAnimate = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentNoteDetailBinding.bind(view)
        visualPublic = null
        visualAnimate = true
        renderVisibility(false, animate = false)

        // Kart/FAB ile eşleşen geçiş adı; düzeni çizilince geçiş başlar
        view.transitionName = if (isNewNote) "fab_new_note" else "note_card_${args.noteId}"
        postponeEnterTransition(400L, TimeUnit.MILLISECONDS)
        view.doOnPreDraw { startPostponedEnterTransition() }

        if (isNewNote) {
            val hasPickedLocation = args.latitude != 0f || args.longitude != 0f
            if (viewModel.hasLocation) {
                // Ekran döndürüldü: ViewModel'deki konum (elle seçilmiş olabilir) korunur
                updateLocationText()
            } else if (hasPickedLocation) {
                // Haritada uzun basılarak seçilen konumu kullan
                viewModel.setLocation(args.latitude.toDouble(), args.longitude.toDouble())
                updateLocationText()
            } else {
                // Yeni not: cihazın anlık konumunu al
                binding.txtNoteLocation.text = "Konum alınıyor..."
                checkLocationPermissionAndFetch()
            }
        }
        // Düzenleme modunda konum, NoteDetailState.Success ile kayıtlı nottan gelir

        (childFragmentManager.findFragmentById(R.id.miniMapFragment) as? SupportMapFragment)
            ?.getMapAsync { map ->
                if (_binding == null) return@getMapAsync
                applyMiniMapType(map)
                map.uiSettings.setAllGesturesEnabled(false)
                map.uiSettings.isMapToolbarEnabled = false
                miniMap = map
                updateMiniMap()
            }

        setupListeners()
        observeViewModel()
        setupPhotoAndShare()
    }

    private fun checkLocationPermissionAndFetch() {
        if (hasLocationPermission()) {
            fetchCurrentLocation()
        } else {
            // İzinleri kullanıcıdan istiyoruz
            locationPermissionRequest.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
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

    /**
     * 1) Cihazın konum servisi (GPS) açık mı kontrol edilir; kapalıysa sistemin
     *    "Konumu aç" penceresi gösterilir.
     * 2) Açıksa tek seferlik, süre sınırlı (15 sn) yüksek doğruluklu konum istenir.
     */
    private fun fetchCurrentLocation() {
        if (_binding == null || !hasLocationPermission()) return
        binding.txtNoteLocation.text = "Konum alınıyor..."
        fetchingLocation = true

        // Cihaz konumu (GPS) zaten açıksa ek ayar penceresi gösterme, doğrudan konumu al
        val locationManager = requireContext().getSystemService(LocationManager::class.java)
        if (locationManager != null && LocationManagerCompat.isLocationEnabled(locationManager)) {
            requestFreshLocation()
            return
        }

        val settingsRequest = LocationSettingsRequest.Builder()
            .addLocationRequest(
                LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L).build()
            )
            .build()

        LocationServices.getSettingsClient(requireContext())
            .checkLocationSettings(settingsRequest)
            .addOnSuccessListener { requestFreshLocation() }
            .addOnFailureListener { exception ->
                if (_binding == null) return@addOnFailureListener
                if (exception is ResolvableApiException) {
                    // Kullanıcıya "Konumu aç" sistem penceresini göster
                    try {
                        locationSettingsRequest.launch(
                            IntentSenderRequest.Builder(exception.resolution).build()
                        )
                    } catch (e: Exception) {
                        showLocationFailed("Konum servisi kapalı.")
                    }
                } else {
                    // Ayar düzeltilemiyorsa yine de konum almayı dene
                    requestFreshLocation()
                }
            }
    }

    @SuppressLint("MissingPermission")
    private fun requestFreshLocation() {
        if (_binding == null || !hasLocationPermission()) return
        // Kullanıcı elle yenilediyse önbellekteki konumu kabul etme
        val maxAgeMillis = if (forceFreshLocation) 0L else 30_000L
        forceFreshLocation = false

        locationCancellationSource?.cancel()
        val cancellationSource = CancellationTokenSource()
        locationCancellationSource = cancellationSource

        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY) // GPS: emülatörde de çalışır
            .setDurationMillis(15_000L)                   // en fazla 15 sn bekle
            .setMaxUpdateAgeMillis(maxAgeMillis)          // 30 sn'den yeni önbellek konumu kabul
            .build()

        fusedLocationClient.getCurrentLocation(request, cancellationSource.token)
            .addOnSuccessListener { location ->
                if (location != null) applyLocation(location) else useLastKnownLocation()
            }
            .addOnFailureListener { useLastKnownLocation() }
    }

    // Anlık konum alınamazsa (süre doldu) son bilinen konumu dene
    @SuppressLint("MissingPermission")
    private fun useLastKnownLocation() {
        if (_binding == null || !hasLocationPermission()) return
        fusedLocationClient.lastLocation
            .addOnSuccessListener { location ->
                if (location != null) applyLocation(location)
                else showLocationFailed("Konum alınamadı.")
            }
            .addOnFailureListener { showLocationFailed("Konum alınamadı.") }
    }

    private fun showLocationFailed(reason: String) {
        val b = _binding ?: return
        fetchingLocation = false
        consentFlow = false
        if (currentLatitude != 0.0 || currentLongitude != 0.0) {
            updateLocationText()
            return
        }
        b.txtNoteLocation.text = "$reason Tekrar denemek için dokun."
    }

    private fun applyLocation(location: Location) {
        // Ekran kapandıysa, kullanıcı yerden seçtiyse ya da kayıtlı konum varsa üstüne yazma
        fetchingLocation = false
        consentFlow = false
        if (_binding == null || locationPickedManually || (!isNewNote && hasLocation)) return
        viewModel.setLocation(location.latitude, location.longitude)
        updateLocationText()
    }

    private fun updateLocationText() {
        val b = _binding ?: return
        // Yakındaki yer adını ViewModel arar; sonuç gelince renderLocation tekrar çağrılır
        viewModel.onLocationChanged(currentLatitude, currentLongitude)
        if (currentLatitude == 0.0 && currentLongitude == 0.0) {
            b.txtNoteLocation.text = "Konum yok. Tekrar denemek için dokun."
        } else {
            renderLocation(viewModel.placeLookup.value)
        }
        updateMiniMap()
    }

    // Konumun küçük harita önizlemesi: konum yoksa gizli, varsa gün batımı rengi işaretçi
    private fun applyMiniMapType(map: GoogleMap) {
        if (viewModel.mapType.value == com.example.geonote.data.repository.MapType.HYBRID) {
            map.mapType = GoogleMap.MAP_TYPE_HYBRID
        } else {
            map.mapType = GoogleMap.MAP_TYPE_NORMAL
            map.setMapStyle(requireContext().normalMapStyle())
        }
    }

    private fun updateMiniMap() {
        val b = _binding ?: return
        if (!hasLocation) {
            b.miniMapContainer.visibility = View.GONE
            return
        }
        b.miniMapContainer.visibility = View.VISIBLE
        val map = miniMap ?: return
        val pos = LatLng(currentLatitude, currentLongitude)
        map.clear()
        map.addMarker(
            MarkerOptions().position(pos).icon(BitmapDescriptorFactory.defaultMarker(15f))
        )
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(pos, 15f))
    }

    // --- Konum izni diyaloğu ---
    private fun showLocationConsentDialog() {
        if (consentDialogShowing || _binding == null) return
        consentDialogShowing = true
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Konumunu kullanalım mı?")
            .setMessage("Herkese açık anılar haritada gösterildiği için konum gerekir. Konumun yalnızca bu anıya eklenir.")
            .setPositiveButton("İzin ver") { _, _ ->
                consentFlow = true
                forceFreshLocation = true
                checkLocationPermissionAndFetch()
            }
            .setNegativeButton("İzin verme") { _, _ -> declineLocation() }
            .setOnDismissListener { consentDialogShowing = false }
            .show()
    }

    private fun declineLocation() {
        val b = _binding ?: return
        b.switchPublic.isChecked = false
        Snackbar.make(b.root, "Konumsuz anılar yalnızca sana görünür (Sadece ben).", Snackbar.LENGTH_LONG).show()
    }

    private fun showOpenSettingsDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Konum izni kapalı")
            .setMessage("Konum izni ayarlardan kapalı. Ayarları açmak ister misin?")
            .setPositiveButton("Ayarları aç") { _, _ ->
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", requireContext().packageName, null))
                )
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    // --- Yer arama (konumu değiştir) ---
    private fun showPlacePicker() {
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx)
        val content = LayoutInflater.from(ctx).inflate(R.layout.sheet_place_picker, null)
        dialog.setContentView(content)
        val edit = content.findViewById<EditText>(R.id.editPlaceQuery)
        val progress = content.findViewById<ProgressBar>(R.id.progressPlaces)
        val empty = content.findViewById<TextView>(R.id.txtPlaceEmpty)
        val list = content.findViewById<LinearLayout>(R.id.listPlaces)

        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = viewModel.searchPlaces(s?.toString().orEmpty())
        })

        val collectJob: Job = viewLifecycleOwner.lifecycleScope.launch {
            launch {
                viewModel.placeSearching.collect { progress.visibility = if (it) View.VISIBLE else View.INVISIBLE }
            }
            viewModel.placeSuggestions.collect { results ->
                list.removeAllViews()
                results.forEach { place ->
                    val row = LayoutInflater.from(ctx).inflate(R.layout.item_place_pick, list, false)
                    row.findViewById<TextView>(R.id.txtPickName).text = place.name
                    row.setOnClickListener {
                        viewModel.setLocation(place.latitude, place.longitude, manual = true)
                        viewModel.onPlacePicked(place)
                        fetchingLocation = false
                        locationCancellationSource?.cancel()
                        updateLocationText()
                        dialog.dismiss()
                    }
                    list.addView(row)
                }
                val typed = edit.text.toString().trim().length >= 2
                empty.visibility = if (results.isEmpty()) View.VISIBLE else View.GONE
                empty.text = if (typed && !viewModel.placeSearching.value) "Sonuç bulunamadı." else "En az 2 harf yazarak yer ara."
            }
        }
        dialog.setOnDismissListener {
            collectJob.cancel()
            viewModel.clearPlaceSearch()
        }
        dialog.show()
        edit.requestFocus()
    }

    // Üst satır: yakındaki yer adı (kalın). Alt satır: koordinat (küçük, soluk).
    private fun renderLocation(lookup: PlaceLookup) {
        val b = _binding ?: return
        // Konum henüz yoksa ("Konum alınıyor..." gibi) mevcut yazıya dokunma
        if (currentLatitude == 0.0 && currentLongitude == 0.0) return
        val coords = String.format(Locale.US, "%.5f, %.5f", currentLatitude, currentLongitude)
        val title = when (lookup) {
            is PlaceLookup.Found -> lookup.name
            PlaceLookup.NotFound -> "Yakındaki yer bulunamadı (tekrar denemek için dokun)"
            else -> "Yakındaki yer aranıyor…"
        }
        val text = SpannableStringBuilder()
        text.append(title, StyleSpan(Typeface.BOLD), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.append("\n")
        val start = text.length
        text.append(coords)
        text.setSpan(RelativeSizeSpan(0.85f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.soluk)),
            start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        b.txtNoteLocation.text = text
    }

    // Kart zemini yeşile/beyaza geçer, kilit ↔ dünya simgesi döner, yardım metni çapraz solar
    private fun renderVisibility(isPublic: Boolean, animate: Boolean) {
        val b = _binding ?: return
        if (visualPublic == isPublic) return
        val first = visualPublic == null
        visualPublic = isPublic
        val doAnimate = animate && !first && ValueAnimator.areAnimatorsEnabled() && ViewCompat.isLaidOut(b.root)
        val card = b.cardPublic.background as? TransitionDrawable
        val inIcon = if (isPublic) b.iconPublic else b.iconPrivate
        val outIcon = if (isPublic) b.iconPrivate else b.iconPublic
        val hint = if (viewModel.isEmailVerified) {
            if (isPublic) "Herkese açık anılar Keşfet'te diğer üyelere görünür." else "Yalnızca sen görürsün."
        } else null

        if (!doAnimate) {
            if (isPublic) card?.startTransition(1) else card?.resetTransition()
            inIcon.animate().cancel(); outIcon.animate().cancel()
            inIcon.alpha = 1f; inIcon.rotationY = 0f
            outIcon.alpha = 0f; outIcon.rotationY = 0f
            if (hint != null) b.txtPublicHint.text = hint
            return
        }
        if (isPublic) card?.startTransition(320) else card?.reverseTransition(320)
        outIcon.animate().cancel(); inIcon.animate().cancel()
        outIcon.animate().alpha(0f).rotationY(if (isPublic) -90f else 90f).scaleX(0.6f).scaleY(0.6f)
            .setDuration(160).setInterpolator(Motion.emphasized)
            .withEndAction { outIcon.rotationY = 0f; outIcon.scaleX = 1f; outIcon.scaleY = 1f }.start()
        inIcon.rotationY = if (isPublic) 90f else -90f
        inIcon.scaleX = 0.6f; inIcon.scaleY = 0.6f
        inIcon.animate().alpha(1f).rotationY(0f).scaleX(1f).scaleY(1f)
            .setStartDelay(120).setDuration(260).setInterpolator(Motion.emphasized).start()
        if (hint != null) {
            b.txtPublicHint.animate().cancel()
            b.txtPublicHint.animate().alpha(0f).setDuration(120).withEndAction {
                _binding?.txtPublicHint?.let {
                    it.text = hint
                    it.animate().alpha(1f).setDuration(200).start()
                }
            }.start()
        }
    }

    private fun setupListeners() {
        binding.fabSaveNote.setOnClickListener { saveAndClose() }

        // Geri tuşu (ve üstteki geri oku, MainActivity onu da buraya yönlendirir):
        // kaydedilmemiş değişiklik varsa önce sor
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            if (hasUnsavedChanges()) {
                showUnsavedChangesDialog()
            } else {
                findNavController().popBackStack()
            }
        }

        binding.btnDelete.setOnClickListener {
            showDeleteConfirmationDialog()
        }

        binding.btnChangePlace.setOnClickListener { showPlacePicker() }

        // Herkese açık anahtarı konumsuz açılırsa konum izni sorulur
        binding.switchPublic.setOnCheckedChangeListener { button, checked ->
            renderVisibility(checked, animate = visualAnimate)
            if (checked && button.isPressed && !hasLocation && !fetchingLocation) showLocationConsentDialog()
        }

        // Konum satırına dokunarak konumu yeniden al
        binding.txtNoteLocation.setOnClickListener {
            if (!hasLocation) {
                // Konum yok: önce izin sorulur
                if (fetchingLocation) return@setOnClickListener
                showLocationConsentDialog()
            } else if (isNewNote && !locationPickedManually) {
                forceFreshLocation = true
                checkLocationPermissionAndFetch()
            } else {
                // Kayıtlı notta konum değişmez; sadece yer adı aramasını yeniden dene
                viewModel.onLocationChanged(currentLatitude, currentLongitude)
            }
        }
    }

    // Kaydet düğmesinin işi: kabul edilirse ekranı kapatır
    private fun saveAndClose() {
        val title = binding.noteTitle.text.toString().trim()
        val description = binding.noteDescription.text.toString().trim()

        if (title.isEmpty() && description.isEmpty()) {
            Toast.makeText(requireContext(), "Lütfen bir başlık veya açıklama gir", Toast.LENGTH_SHORT).show()
            return
        }
        // Konum bilgisiyle birlikte kaydediyoruz
        val accepted = viewModel.saveNote(
            title = title,
            description = description,
            latitude = currentLatitude,
            longitude = currentLongitude,
            isPublic = binding.switchPublic.isChecked
        )
        // Reddedildiyse ekran açık kalır, hata saveError ile toast (ya da konum izni diyaloğu) olarak gösterilir
        if (accepted) {
            binding.fabSaveNote.isEnabled = false // çift dokunuşa karşı
            if (viewModel.needsReview(title, description, binding.switchPublic.isChecked)) {
                Toast.makeText(requireContext(), "Anın kaydedildi. İncelendikten sonra herkese açılacak.", Toast.LENGTH_LONG).show()
            } else if (currentLatitude == 0.0 && currentLongitude == 0.0) {
                Toast.makeText(requireContext(), "Anı konumsuz kaydedildi, haritada görünmeyecek.", Toast.LENGTH_SHORT).show()
            }
            findNavController().popBackStack()
        }
    }

    // Karşılaştırmayı ViewModel yapar (MVVM); Fragment sadece ekrandaki değerleri verir
    private fun hasUnsavedChanges(): Boolean = viewModel.hasUnsavedChanges(
        title = binding.noteTitle.text.toString(),
        description = binding.noteDescription.text.toString(),
        isPublic = binding.switchPublic.isChecked,
        latitude = currentLatitude,
        longitude = currentLongitude
    )

    private fun showUnsavedChangesDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Değişiklikler kaydedilsin mi?")
            .setMessage("Bu anıda kaydedilmemiş değişiklikler var.")
            .setPositiveButton("Kaydet") { _, _ -> saveAndClose() }
            .setNegativeButton("Kaydetme") { _, _ -> findNavController().popBackStack() }
            .setNeutralButton("İptal", null)
            .show()
    }

    private fun showDeleteConfirmationDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Anıyı sil")
            .setMessage("Bu anıyı silmek istediğinden emin misin?")
            .setPositiveButton("Evet") { _, _ ->
                viewModel.deleteCurrentNote {
                    if (_binding == null) return@deleteCurrentNote
                    Toast.makeText(requireContext(), "Anı silindi", Toast.LENGTH_SHORT).show()
                    findNavController().popBackStack()
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    // Doğrulanmamış kullanıcı herkese açık yapamaz; var olan açık notu kapatabilir
    private fun updatePublicSwitchEnabled() {
        binding.switchPublic.isEnabled = viewModel.isEmailVerified || binding.switchPublic.isChecked
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.placeLookup.collect { renderLocation(it) }
            }
        }
        updatePublicSwitchEnabled()
        binding.txtPublicHint.text = if (viewModel.isEmailVerified) {
            "Yalnızca sen görürsün."
        } else {
            "Paylaşmak için önce e-postanı doğrula (Profil sekmesi)."
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.askLocationConsent.collect { showLocationConsentDialog() }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.saveError.collect { message ->
                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.noteDetailState.collect { state ->
                when (state) {
                    is NoteViewModel.NoteDetailState.Loading -> {
                        // Not yüklenirken boş halinin kaydedilmesini engelle
                        binding.fabSaveNote.isEnabled = false
                    }
                    is NoteViewModel.NoteDetailState.Empty -> {
                        binding.fabSaveNote.isEnabled = true
                        binding.btnDelete.visibility = View.GONE
                    }
                    is NoteViewModel.NoteDetailState.Success -> {
                        binding.fabSaveNote.isEnabled = true
                        binding.btnDelete.visibility = View.VISIBLE
                        binding.noteTitle.setText(state.note.title)
                        binding.noteDescription.setText(state.note.description)
                        // Düzenleme modundaysak mevcut notun koordinatlarını koruyoruz
                        // Yeniden çizimde (döndürme) elle seçilen yeri kayıtlı konumla ezme
                        if (!viewModel.locationPickedManually) {
                            viewModel.setLocation(state.note.latitude, state.note.longitude)
                        }
                        updateLocationText()
                        // Açılış durumu animasyonsuz çizilir
                        visualAnimate = false
                        binding.switchPublic.isChecked = state.note.isPublic
                        renderVisibility(state.note.isPublic, animate = false)
                        visualAnimate = true
                        updatePublicSwitchEnabled()
                    }
                    is NoteViewModel.NoteDetailState.Error -> {
                        binding.fabSaveNote.isEnabled = true
                        Toast.makeText(requireContext(), state.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        locationCancellationSource?.cancel()
        locationCancellationSource = null
        miniMap = null
        _binding = null
    }
}
