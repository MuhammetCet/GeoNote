package com.example.geonote.ui.discover

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.ImageView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.example.geonote.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.example.geonote.databinding.FragmentPublicNoteBinding
import com.example.geonote.ui.common.ReportReasons
import com.example.geonote.ui.common.showReportDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@AndroidEntryPoint
class PublicNoteFragment : Fragment(R.layout.fragment_public_note) {

    private val viewModel: PublicNoteViewModel by viewModels()

    private var _binding: FragmentPublicNoteBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentPublicNoteBinding.bind(view)
        // Sayfa ekranın en üstünden başlar (MainActivity): gökyüzü sahnesi durum çubuğu + araç çubuğu
        // kadar uzar, böylece içerik kartı yine aynı yerde durur
        val baseHeroHeight = binding.heroPublic.layoutParams.height
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.heroPublic) { hero, insets ->
            val top = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()).top
            val tv = android.util.TypedValue()
            val actionBar = if (requireContext().theme.resolveAttribute(android.R.attr.actionBarSize, tv, true))
                android.util.TypedValue.complexToDimensionPixelSize(tv.data, resources.displayMetrics) else 0
            hero.layoutParams = hero.layoutParams.apply { height = baseHeroHeight + top + actionBar }
            insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(binding.heroPublic)

        binding.btnHelpful.setOnClickListener { viewModel.toggleHelpful() }
        binding.btnUnhelpful.setOnClickListener { viewModel.toggleUnhelpful() }
        binding.txtPublicAuthor.setOnClickListener {
            val loaded = viewModel.state.value as? PublicNoteState.Loaded ?: return@setOnClickListener
            val nav = findNavController()
            if (nav.currentDestination?.id != R.id.publicNoteFragment) return@setOnClickListener
            nav.navigate(PublicNoteFragmentDirections.publicNoteToProfile(loaded.note.ownerId))
        }

        // "Şikayet et" menüsü kendi notumda gizlenir
        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                menuInflater.inflate(R.menu.menu_public_note, menu)
            }

            override fun onPrepareMenu(menu: Menu) {
                val loaded = viewModel.state.value as? PublicNoteState.Loaded
                menu.findItem(R.id.action_report)?.isVisible = loaded != null && !loaded.isMine
                menu.findItem(R.id.action_report_user)?.isVisible = loaded != null && !loaded.isMine
                menu.findItem(R.id.action_block)?.isVisible = loaded != null && !loaded.isMine
                menu.findItem(R.id.action_share)?.isVisible = loaded?.note?.isPublic == true
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                if (menuItem.itemId == R.id.action_share) {
                    share()
                    return true
                }
                if (menuItem.itemId == R.id.action_block) {
                    showBlockDialog()
                    return true
                }
                if (menuItem.itemId == R.id.action_report_user) {
                    val name = (viewModel.state.value as? PublicNoteState.Loaded)?.note?.ownerName.orEmpty()
                    requireContext().showReportDialog("$name neden şikayet ediliyor?", ReportReasons.USER) { viewModel.reportAuthor(it) }
                    return true
                }
                if (menuItem.itemId != R.id.action_report) return false
                requireContext().showReportDialog("Bu anı neden şikayet ediliyor?", ReportReasons.NOTE) { viewModel.report(it) }
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.state.collect {
                        render(it)
                        requireActivity().invalidateOptionsMenu()
                    }
                }
                launch {
                    viewModel.authorBlocked.collect { name ->
                        Toast.makeText(requireContext(), "$name engellendi.", Toast.LENGTH_SHORT).show()
                        findNavController().navigateUp()
                    }
                }
                launch { viewModel.photo.collectLatest { renderPhoto(it) } }
                launch { viewModel.locationLabel.collect { binding.txtPublicLocation.text = it } }
                launch {
                    viewModel.message.collect {
                        Toast.makeText(requireContext(), it, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun render(state: PublicNoteState) {
        binding.progressPublicNote.isVisible = state is PublicNoteState.Loading
        when (state) {
            is PublicNoteState.Loaded -> {
                val note = state.note
                binding.txtPublicTitle.text = note.title.ifBlank { "(Başlıksız anı)" }
                binding.txtPublicDescription.text = note.description
                binding.txtPublicAuthor.text = note.ownerName
                // Avatar: yalnız görsel, adın ilk harfi
                binding.txtPublicAvatar.text =
                    note.ownerName.trim().take(1).uppercase(Locale("tr")).ifEmpty { "?" }
                binding.txtPublicDate.text =
                    SimpleDateFormat("dd MMMM yyyy", Locale("tr")).format(Date(note.timestamp))
                binding.btnHelpful.text = "👍 Faydalı buldum (${note.helpfulCount})"
                // Önce checkable, sonra checked: aksi halde işaretli görünüm çizilmez
                binding.btnHelpful.isCheckable = true
                binding.btnHelpful.isChecked = state.helpfulByMe
                binding.btnHelpful.isVisible = !state.isMine
                binding.btnUnhelpful.text = "👎 Faydasız buldum (${note.unhelpfulCount})"
                binding.btnUnhelpful.isCheckable = true
                binding.btnUnhelpful.isChecked = state.unhelpfulByMe
                binding.btnUnhelpful.isVisible = !state.isMine
                binding.rowVotes.isVisible = !state.isMine
                binding.txtPublicDescription.isVisible = true
                binding.txtPublicAuthor.isVisible = true
                binding.txtPublicAvatar.isVisible = true
                binding.txtPublicDate.isVisible = true
                binding.txtPublicLocation.isVisible = true
            }
            is PublicNoteState.Error -> {
                binding.txtPublicTitle.text = state.message
                binding.txtPublicDescription.isVisible = false
                binding.txtPublicAuthor.isVisible = false
                binding.txtPublicAvatar.isVisible = false
                binding.txtPublicDate.isVisible = false
                binding.txtPublicLocation.isVisible = false
                binding.btnHelpful.isVisible = false
                binding.btnUnhelpful.isVisible = false
                binding.rowVotes.isVisible = false
            }
            PublicNoteState.Loading -> {
                binding.txtPublicDescription.isVisible = false
                binding.txtPublicAuthor.isVisible = false
                binding.txtPublicAvatar.isVisible = false
                binding.txtPublicDate.isVisible = false
                binding.txtPublicLocation.isVisible = false
                binding.btnHelpful.isVisible = false
                binding.btnUnhelpful.isVisible = false
                binding.rowVotes.isVisible = false
            }
        }
    }

    private suspend fun renderPhoto(bytes: ByteArray?) {
        val bitmap = bytes?.let {
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }
        val b = _binding ?: return
        b.imgPublicCover.clipToOutline = true
        b.imgPublicCover.isVisible = bitmap != null
        b.imgPublicCover.setImageBitmap(bitmap)
        if (bitmap != null) b.imgPublicCover.setOnClickListener { showFullPhoto(bitmap) }
    }

    // Tam ekran görüntüleyici: siyah zemin, dokununca ya da geri tuşuyla kapanır
    private fun showFullPhoto(bitmap: Bitmap) {
        val dialog = Dialog(requireContext(), android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val image = ImageView(requireContext())
        image.setImageBitmap(bitmap)
        image.scaleType = ImageView.ScaleType.FIT_CENTER
        image.contentDescription = "Fotoğraf; kapatmak için dokun"
        image.setOnClickListener { dialog.dismiss() }
        dialog.setContentView(image)
        dialog.show()
    }

    private var sharing = false

    private fun share() {
        if (sharing) return
        val request = viewModel.shareRequest() ?: return
        sharing = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                shareMemory(requireContext(), request)
            } finally {
                sharing = false
            }
        }
    }

    private fun showBlockDialog() {
        val name = (viewModel.state.value as? PublicNoteState.Loaded)?.note?.ownerName ?: return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("$name engellensin mi?")
            .setMessage(R.string.block_explanation)
            .setPositiveButton("Engelle") { _, _ -> viewModel.blockAuthor() }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
