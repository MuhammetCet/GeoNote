package com.example.geonote.ui.moderation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.geonote.R
import com.example.geonote.data.repository.ModerationItem
import com.example.geonote.databinding.FragmentModerationBinding
import com.example.geonote.databinding.ItemModerationBinding
import com.example.geonote.ui.notes.CoverImages
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

// Yönetim: onay bekleyen anılar ve adlar ile şikâyetler. Profil'deki düğme yalnız yöneticide görünür.
@AndroidEntryPoint
class ModerationFragment : Fragment(R.layout.fragment_moderation) {

    private val viewModel: ModerationViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentModerationBinding.bind(view)
        val adapter = ModerationAdapter(onApprove = viewModel::approve, onReject = ::confirmReject)
        binding.listModeration.layoutManager = LinearLayoutManager(requireContext())
        binding.listModeration.adapter = adapter
        binding.btnModerationRetry.setOnClickListener { viewModel.load() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.state.collect { state ->
                        val items = (state as? ModerationState.Loaded)?.items
                        adapter.submitList(items.orEmpty())
                        binding.progressModeration.isVisible = state is ModerationState.Loading
                        binding.btnModerationRetry.isVisible = state is ModerationState.Error
                        binding.txtModerationEmpty.isVisible = state is ModerationState.Error || items?.isEmpty() == true
                        binding.txtModerationEmpty.text =
                            if (state is ModerationState.Error) "Liste yüklenemedi." else "Bekleyen iş yok 🎉"
                    }
                }
                launch {
                    viewModel.message.collect { Toast.makeText(requireContext(), it, Toast.LENGTH_SHORT).show() }
                }
            }
        }
    }

    // Kişinin bütün paylaşımlarını etkileyen karar yanlışlıkla verilmesin
    private fun confirmReject(item: ModerationItem) {
        if (item !is ModerationItem.ReportedUser) return viewModel.reject(item)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("${item.name} durdurulsun mu?")
            .setMessage("Yayındaki anıları kaldırılır, yeni paylaşımları önce senin onayına düşer.")
            .setPositiveButton("Durdur") { _, _ -> viewModel.reject(item) }
            .setNegativeButton("Vazgeç", null)
            .show()
    }
}

private class ModerationAdapter(
    private val onApprove: (ModerationItem) -> Unit,
    private val onReject: (ModerationItem) -> Unit
) : ListAdapter<ModerationItem, ModerationAdapter.Holder>(Diff) {

    class Holder(val binding: ItemModerationBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemModerationBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        val b = holder.binding
        val note = when (item) {
            is ModerationItem.PendingNote -> item.note
            is ModerationItem.ReportedNote -> item.note
            else -> null
        }
        CoverImages.bindThumb(b.imgThumb, note?.thumb.orEmpty())
        b.txtKind.text = when (item) {
            is ModerationItem.PendingNote -> "Onay bekleyen anı"
            is ModerationItem.PendingName -> "Onay bekleyen kullanıcı adı"
            is ModerationItem.ReportedNote -> "Şikayet edilen anı · ${summary(item.reasons)}"
            is ModerationItem.ReportedUser -> "Şikayet edilen kişi · ${summary(item.reasons)}"
        }
        b.txtTitle.text = when (item) {
            is ModerationItem.PendingName -> item.name
            is ModerationItem.ReportedUser -> item.name
            else -> note?.title.orEmpty().ifBlank { "(Başlıksız anı)" }
        }
        b.txtBody.text = note?.let { "${it.description}\n— ${it.ownerName}".trim() }.orEmpty()
        b.txtBody.isVisible = note != null
        b.btnApprove.text = when (item) {
            is ModerationItem.PendingNote -> "Yayınla"
            is ModerationItem.PendingName -> "Onayla"
            else -> "Sorun yok"
        }
        b.btnReject.text = when (item) {
            is ModerationItem.PendingNote, is ModerationItem.PendingName -> "Reddet"
            is ModerationItem.ReportedNote -> "Yayından kaldır"
            is ModerationItem.ReportedUser -> "Durdur"
        }
        b.btnApprove.setOnClickListener { onApprove(item) }
        b.btnReject.setOnClickListener { onReject(item) }
    }

    // "Spam (2), Diğer"
    private fun summary(reasons: List<String>) = reasons.groupingBy { it }.eachCount().entries
        .joinToString { (reason, count) -> if (count > 1) "$reason ($count)" else reason }

    private object Diff : DiffUtil.ItemCallback<ModerationItem>() {
        override fun areItemsTheSame(a: ModerationItem, b: ModerationItem) = a.key == b.key
        override fun areContentsTheSame(a: ModerationItem, b: ModerationItem) = a == b
    }
}
