package com.example.geonote.ui.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.geonote.R
import com.example.geonote.data.model.ProfileDetails
import com.example.geonote.databinding.SheetEditProfileBinding
import com.example.geonote.ui.common.openPrivacyPolicy
import com.example.geonote.ui.common.openTerms
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

// Profil düzenleme penceresi: ProfileFragment ile aynı ProfileViewModel'i paylaşır
@AndroidEntryPoint
class EditProfileSheet : BottomSheetDialogFragment() {

    private val viewModel: ProfileViewModel by viewModels({ requireParentFragment() })

    private var _binding: SheetEditProfileBinding? = null
    private val binding get() = _binding!!

    override fun getTheme(): Int = R.style.ThemeOverlay_GeoNote_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = SheetEditProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val loaded = viewModel.state.value as? ProfileState.Loaded
        val profile = loaded?.profile
        if (savedInstanceState == null && profile != null) {
            binding.editBio.setText(profile.bio)
            binding.editCity.setText(profile.city)
            val socials = loaded.socials
            binding.editInstagram.setText(socials?.instagram.orEmpty())
            binding.editX.setText(socials?.x.orEmpty())
            binding.editTiktok.setText(socials?.tiktok.orEmpty())
            binding.editFacebook.setText(socials?.facebook.orEmpty())
            binding.switchSocialsPublic.isChecked = loaded.socialsPublic
        }
        val selected = if (savedInstanceState == null) {
            profile?.interests.orEmpty().toSet()
        } else {
            savedInstanceState.getStringArrayList(KEY_INTERESTS).orEmpty().toSet()
        }
        ProfileDetails.INTERESTS.forEach { interest ->
            // Stilli XML şablonundan üretiyoruz: kodla stilsiz oluşturulan çip tıklanamıyordu
            val chip = layoutInflater.inflate(
                R.layout.item_interest_chip, binding.chipGroupEditInterests, false
            ) as Chip
            chip.id = View.generateViewId()
            chip.text = interest
            chip.isChecked = interest in selected
            chip.setOnCheckedChangeListener { _, _ -> updateChipLimit() }
            binding.chipGroupEditInterests.addView(chip)
        }
        updateChipLimit()

        binding.btnSaveProfile.setOnClickListener {
            // Doğrulama + tek seferde kaydetme ViewModel'de; pencere profileSaved olayıyla kapanır
            viewModel.saveProfile(
                bio = binding.editBio.text?.toString().orEmpty(),
                city = binding.editCity.text?.toString().orEmpty(),
                interests = selectedInterests(),
                instagram = binding.editInstagram.text?.toString().orEmpty(),
                x = binding.editX.text?.toString().orEmpty(),
                tiktok = binding.editTiktok.text?.toString().orEmpty(),
                facebook = binding.editFacebook.text?.toString().orEmpty(),
                public = binding.switchSocialsPublic.isChecked
            )
        }

        binding.btnBlockedUsers.setOnClickListener {
            viewModel.requestBlockedList() // listeyi profil ekranı gösterir
            dismiss()
        }

        binding.btnTerms.setOnClickListener { requireContext().openTerms() }
        binding.btnPrivacy.setOnClickListener { requireContext().openPrivacyPolicy() }

        binding.btnDeleteAccount.setOnClickListener {
            // Pencere kapanır, onay penceresini profil ekranı açar
            val parent = requireParentFragment() as? ProfileFragment
            dismiss()
            parent?.showDeleteAccountDialog()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.profileSaved.collect { dismiss() } }
                launch {
                    viewModel.profileSaving.collect { saving ->
                        binding.btnSaveProfile.isEnabled = !saving
                        binding.btnSaveProfile.text = if (saving) "Kaydediliyor…" else "Kaydet"
                    }
                }
            }
        }
    }

    private fun chips(): List<Chip> =
        (0 until binding.chipGroupEditInterests.childCount)
            .mapNotNull { binding.chipGroupEditInterests.getChildAt(it) as? Chip }

    private fun selectedInterests(): List<String> =
        chips().filter { it.isChecked }.map { it.text.toString() }

    // 5 ilgi alanı seçilince seçilmeyenler devre dışı kalır
    private fun updateChipLimit() {
        val all = chips()
        val full = all.count { it.isChecked } >= ProfileDetails.MAX_INTERESTS
        all.forEach { it.isEnabled = it.isChecked || !full }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (_binding != null) {
            outState.putStringArrayList(KEY_INTERESTS, ArrayList(selectedInterests()))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "EditProfileSheet"
        private const val KEY_INTERESTS = "interests"
    }
}
