package com.example.geonote.ui.profile

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.geonote.ui.discover.PublicNotesAdapter
import com.example.geonote.MainActivity
import com.example.geonote.R
import com.example.geonote.data.repository.BlockedUser
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.example.geonote.databinding.DialogDeleteAccountBinding
import com.example.geonote.databinding.FragmentProfileBinding
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import com.example.geonote.ui.common.ReportReasons
import com.example.geonote.ui.common.showReportDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@AndroidEntryPoint
class ProfileFragment : Fragment() {

    private val viewModel: ProfileViewModel by viewModels()

    private lateinit var adapter: PublicNotesAdapter

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    // Android'in sistem fotoğraf seçicisi: izin istemeden sadece seçilen fotoğrafa erişim verir
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.setPhoto(uri.toString())
    }

    // Aynı fotoğrafı her çizimde yeniden çözmemek için son çözülen
    private var shownPhoto: String? = null
    private var shownBitmap: Bitmap? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_profile, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentProfileBinding.bind(view)

        adapter = PublicNotesAdapter { note ->
            val nav = findNavController()
            // Çift dokunma koruması + bulunulan ekrana uygun action
            // (İki hedef aynı fragment sınıfını kullandığı için Safe Args yerine action id + Bundle)
            val actionId = when (nav.currentDestination?.id) {
                R.id.profileFragment -> R.id.profileToPublicNote
                R.id.userProfileFragment -> R.id.userProfileToPublicNote
                else -> null
            }
            if (actionId != null) nav.navigate(actionId, Bundle().apply { putString("noteId", note.id) })
        }
        binding.profileNotesList.layoutManager = LinearLayoutManager(requireContext())
        binding.profileNotesList.adapter = adapter

        binding.btnResendVerification.setOnClickListener { viewModel.resendVerification() }
        binding.btnRefreshVerification.setOnClickListener { viewModel.refreshVerification() }
        binding.btnSignOut.setOnClickListener { viewModel.requestSignOut() }
        binding.btnProfileRetry.setOnClickListener { viewModel.retry() }
        binding.btnEditProfile.setOnClickListener { showEditSheet() }
        binding.btnBlockUser.setOnClickListener { onBlockClicked() }
        binding.btnReportUser.setOnClickListener {
            val name = (viewModel.state.value as? ProfileState.Loaded)?.profile?.displayName ?: return@setOnClickListener
            requireContext().showReportDialog("$name neden şikayet ediliyor?", ReportReasons.USER) { viewModel.reportUser(it) }
        }
        binding.btnModeration.setOnClickListener {
            val nav = findNavController()
            if (nav.currentDestination?.id == R.id.profileFragment) nav.navigate(R.id.profileToModeration)
        }
        binding.avatarContainer.setOnClickListener {
            if (binding.btnChangePhoto.isVisible) showPhotoOptions()
        }
        binding.txtProfileBio.setOnClickListener {
            if (binding.btnEditProfile.isVisible) showEditSheet()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect { render(it) } }
                launch {
                    viewModel.message.collect {
                        Toast.makeText(requireContext(), it, Toast.LENGTH_SHORT).show()
                    }
                }
                launch { viewModel.signOutWarning.collect { showSignOutWarning(it) } }
                launch {
                    viewModel.moderationCount.collect { count ->
                        binding.btnModeration.isVisible = count != null
                        binding.btnModeration.text = if (count == null || count == 0) "🛡️ Yönetim" else "🛡️ Yönetim ($count bekliyor)"
                    }
                }
                launch { viewModel.blockedList.collect { showBlockedList(it) } }
                launch { viewModel.signedOut.collect { restartApp() } }
                launch { viewModel.photoBusy.collect { binding.progressPhoto.isVisible = it } }
            }
        }

        // Sekmede argüman yok (kendi profilim); başka profilde userId gelir
        val userId = arguments?.getString("userId").orEmpty()
        viewModel.load(userId)
        if (userId.isEmpty()) viewModel.refreshModeration()
    }

    private fun render(state: ProfileState) {
        binding.progressProfile.isVisible = state is ProfileState.Loading
        binding.blockProfileError.isVisible = false
        when (state) {
            is ProfileState.Loaded -> renderLoaded(state)
            is ProfileState.Error -> {
                binding.txtProfileError.text = state.message
                binding.txtProfileAvatar.text = ""
                binding.txtProfileJoined.text = ""
                listOf(
                    binding.txtProfileCity, binding.txtProfileDot, binding.txtProfileBio,
                    binding.chipGroupProfileInterests, binding.rowSocials, binding.txtSocialsPrivate,
                    binding.btnEditProfile, binding.btnBlockUser, binding.btnReportUser, binding.bannerVerify,
                    binding.txtProfileNotesHeader, binding.txtProfileNoPublic, binding.imgProfilePhoto, binding.btnChangePhoto,
                    binding.avatarContainer, binding.txtProfileName, binding.layoutProfileStats
                ).forEach { it.isVisible = false }
                binding.blockProfileError.isVisible = true
                // Kendi profilimde yükleme başarısız olsa da çıkış yapılabilmeli
                binding.btnSignOut.isVisible = state.isMe
                adapter.submitList(emptyList())
            }
            ProfileState.Loading -> Unit
        }
    }

    // Base64 fotoğrafı arka planda güvenle çözüp avatarda gösterir; yoksa/güvensizse baş harf görünür
    private fun renderPhoto(photo: String) {
        if (photo == shownPhoto) {
            binding.imgProfilePhoto.setImageBitmap(shownBitmap)
            binding.imgProfilePhoto.isVisible = shownBitmap != null
            return
        }
        shownPhoto = photo
        shownBitmap = null
        binding.imgProfilePhoto.setImageBitmap(null)
        binding.imgProfilePhoto.isVisible = false
        if (photo.isBlank()) return
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.Default) { decodeSafely(photo) }
            // Bu arada başka fotoğraf geldiyse veya ekran kapandıysa sonucu yok say
            if (_binding == null || shownPhoto != photo) return@launch
            shownBitmap = bitmap
            binding.imgProfilePhoto.setImageBitmap(bitmap)
            binding.imgProfilePhoto.isVisible = bitmap != null
        }
    }

    // Sıkıştırma bombasına karşı: önce boyutlara bak, büyükse reddet, değilse <= 512 px'e küçülterek çöz
    private fun decodeSafely(photo: String): Bitmap? = try {
        val bytes = Base64.decode(photo, Base64.DEFAULT)
        if (bytes.size > MAX_PHOTO_BYTES) {
            null
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0 || w > MAX_PHOTO_SIDE || h > MAX_PHOTO_SIDE) {
                null
            } else {
                var sample = 1
                while (maxOf(w, h) / sample > TARGET_PHOTO_SIDE) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun showPhotoOptions() {
        val hasPhoto = shownBitmap != null
        val options = if (hasPhoto) arrayOf("Galeriden fotoğraf seç", "Fotoğrafı kaldır") else arrayOf("Galeriden fotoğraf seç")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Profil fotoğrafı")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    1 -> viewModel.removePhoto()
                }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun renderLoaded(state: ProfileState.Loaded) {
        val profile = state.profile
        binding.avatarContainer.isVisible = true
        binding.txtProfileName.isVisible = true
        binding.layoutProfileStats.isVisible = true
        binding.txtProfileName.text = profile.displayName
        // Avatar: yalnız görsel, adın ilk harfi
        binding.txtProfileAvatar.text = profile.displayName.trim().take(1)
            .uppercase(Locale("tr")).ifEmpty { "?" }
        renderPhoto(profile.photo)
        binding.btnChangePhoto.isVisible = state.isMe
        // Erişilebilirlik: eylem rozette değil kapsayıcıda (yalnız kendi profilimde)
        binding.avatarContainer.apply {
            isClickable = state.isMe
            isFocusable = state.isMe
            contentDescription = if (state.isMe) "Profil fotoğrafını değiştir" else null
            importantForAccessibility = if (state.isMe) View.IMPORTANT_FOR_ACCESSIBILITY_YES
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val date = SimpleDateFormat("MMMM yyyy", Locale("tr")).format(Date(profile.createdAt))
        binding.txtProfileJoined.text = "Katılma: $date" + when {
            !state.isMe -> ""
            profile.nameStatus == "pending" -> "\nKullanıcı adın onay bekliyor"
            profile.nameStatus == "rejected" -> "\nPaylaşımların onaya tabi"
            else -> ""
        }

        val hasCity = profile.city.isNotBlank()
        binding.txtProfileCity.isVisible = hasCity
        binding.txtProfileDot.isVisible = hasCity
        binding.txtProfileCity.text = "🏠 ${profile.city}"

        // Hakkımda: boşsa yalnız kendi profilimde yönlendirici ipucu
        val bio = binding.txtProfileBio
        if (profile.bio.isNotBlank()) {
            bio.isVisible = true
            bio.text = profile.bio
            bio.setTypeface(null, Typeface.NORMAL)
            bio.setTextColor(requireContext().getColor(R.color.murekkep_85))
        } else if (state.isMe) {
            bio.isVisible = true
            bio.text = "Kendinden biraz bahset… (Profili Düzenle)"
            bio.setTypeface(null, Typeface.ITALIC)
            bio.setTextColor(requireContext().getColor(R.color.soluk))
        } else {
            bio.isVisible = false
        }

        val chips = binding.chipGroupProfileInterests
        chips.removeAllViews()
        profile.interests.forEach { interest ->
            val chip = Chip(requireContext(), null, 0).apply {
                setChipDrawable(ChipDrawable.createFromAttributes(
                    requireContext(), null, 0, R.style.Widget_GeoNote_Chip_Static))
                text = interest
                isClickable = false
                isCheckable = false
                setTextColor(requireContext().getColor(R.color.okyanus))
                textSize = 13f
            }
            chips.addView(chip)
        }
        chips.isVisible = profile.interests.isNotEmpty()

        val socials = state.socials
        val buttons = listOf(
            Triple(binding.btnSocialInstagram, socials?.instagram.orEmpty(), "https://instagram.com/"),
            Triple(binding.btnSocialX, socials?.x.orEmpty(), "https://x.com/"),
            Triple(binding.btnSocialTiktok, socials?.tiktok.orEmpty(), "https://tiktok.com/@"),
            Triple(binding.btnSocialFacebook, socials?.facebook.orEmpty(), "https://facebook.com/")
        )
        buttons.forEach { (button, user, base) ->
            button.isVisible = user.isNotEmpty()
            button.setOnClickListener { openLink(base + Uri.encode(user)) }
        }
        binding.rowSocials.isVisible = buttons.any { it.second.isNotEmpty() }
        binding.txtSocialsPrivate.isVisible = state.isMe && !state.socialsPublic && binding.rowSocials.isVisible

        val stats = state.stats
        binding.colStatNotes.isVisible = stats.notes != null
        binding.dividerStatNotes.isVisible = stats.notes != null
        binding.txtStatNotes.text = (stats.notes ?: 0).toString()
        binding.txtStatPublic.text = stats.publicNotes.toString()
        binding.txtStatHelpful.text = stats.helpfulReceived.toString()

        // Kendi profilime özel öğeler
        binding.btnEditProfile.isVisible = state.isMe
        binding.btnSignOut.isVisible = state.isMe
        binding.bannerVerify.isVisible = state.isMe && !state.isVerified

        binding.btnBlockUser.isVisible = !state.isMe
        binding.btnReportUser.isVisible = !state.isMe
        binding.btnBlockUser.text = if (state.isBlocked) "Engeli kaldır" else "Kullanıcıyı engelle"

        val shownNotes = if (state.isBlocked) emptyList() else state.publicNotes
        adapter.submitList(shownNotes)
        binding.txtProfileNotesHeader.text = "Herkese açık anılar (${shownNotes.size})"
        binding.txtProfileNotesHeader.isVisible = shownNotes.isNotEmpty()
        binding.txtProfileNoPublic.isVisible = shownNotes.isEmpty()
        binding.txtProfileNoPublic.text =
            if (state.isBlocked) "Bu kullanıcıyı engelledin. Anıları gizli."
            else getString(R.string.profile_no_public)
    }

    private fun onBlockClicked() {
        val state = viewModel.state.value as? ProfileState.Loaded ?: return
        if (state.isBlocked) {
            viewModel.toggleBlock()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("${state.profile.displayName} engellensin mi?")
            .setMessage(R.string.block_explanation)
            .setPositiveButton("Engelle") { _, _ -> viewModel.toggleBlock() }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    // Engellenenler: ada dokununca engel kaldırma onayı
    private fun showBlockedList(users: List<BlockedUser>) {
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Engellenen kullanıcılar")
            .setNegativeButton("Kapat", null)
        if (users.isEmpty()) dialog.setMessage("Engellediğin kimse yok.")
        else dialog.setItems(users.map { it.name.ifBlank { "Adsız kullanıcı" } }.toTypedArray()) { _, which ->
            val user = users[which]
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("${user.name} için engel kaldırılsın mı?")
                .setPositiveButton("Engeli kaldır") { _, _ -> viewModel.unblock(user) }
                .setNegativeButton("Vazgeç", null)
                .show()
        }
        dialog.show()
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(requireContext(), "Bağlantı açılamadı.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEditSheet() {
        if (childFragmentManager.findFragmentByTag(EditProfileSheet.TAG) == null) {
            EditProfileSheet().show(childFragmentManager, EditProfileSheet.TAG)
        }
    }

    private var signOutDialog: AlertDialog? = null

    private fun showSignOutWarning(count: Int) {
        if (signOutDialog?.isShowing == true) return // çift dokunuş
        val message = if (count == 0) "Anıların bulutta güvende. Tekrar giriş yapınca geri gelirler."
        else "$count anı henüz buluta gönderilmedi. Çıkış yaparsan bu anılar silinir; internetsizken gizliye çevirdiğin anılar sunucuda herkese açık kalabilir. Önce internete bağlanıp birkaç saniye beklemen önerilir."
        signOutDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Çıkış yapmak istiyor musun?")
            .setMessage(message)
            .setPositiveButton("Çıkış yap") { _, _ -> viewModel.confirmSignOut() }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    // Hesap silme: şifreyle yeniden doğrulama. Düğme pencereyi kapatmaz; hata satır içi, ilerleme çubuklu
    fun showDeleteAccountDialog() {
        val dialogBinding = DialogDeleteAccountBinding.inflate(layoutInflater)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Hesabını silmek istiyor musun?")
            .setView(dialogBinding.root)
            .setPositiveButton("Hesabımı sil", null)
            .setNegativeButton("Vazgeç", null)
            .create()
        dialog.show()
        val delete = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        delete.setTextColor(requireContext().getColor(R.color.kirmizi_koyu))
        delete.setOnClickListener {
            dialogBinding.layoutDeletePassword.error = null
            viewModel.deleteAccount(dialogBinding.editDeletePassword.text?.toString().orEmpty())
        }
        // Pencere açık kaldığı sürece ilerleme ve hata izlenir
        val job = viewLifecycleOwner.lifecycleScope.launch {
            launch {
                viewModel.deleting.collect { busy ->
                    dialogBinding.progressDelete.isVisible = busy
                    dialogBinding.editDeletePassword.isEnabled = !busy
                    delete.isEnabled = !busy
                    cancel.isEnabled = !busy
                    dialog.setCancelable(!busy)
                }
            }
            launch { viewModel.deleteError.collect { dialogBinding.layoutDeletePassword.error = it } }
        }
        dialog.setOnDismissListener { job.cancel() }
    }

    // Çıkıştan sonra uygulamayı yeni görevle başlatıyoruz: alt menü sekme durumunu (ve
    // ViewModel'leri) saklar; eski kullanıcının ViewModel'i yeni oturuma sızmasın diye
    // tüm ViewModel'ler sıfırdan oluşturulmalı.
    private fun restartApp() {
        startActivity(
            Intent(requireContext(), MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
    }

    private companion object {
        const val MAX_PHOTO_BYTES = 200_000
        const val MAX_PHOTO_SIDE = 1024
        const val TARGET_PHOTO_SIDE = 512
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
