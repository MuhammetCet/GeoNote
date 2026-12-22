package com.example.geonote.ui.discover

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.geonote.data.model.PublicNote
import com.example.geonote.databinding.ItemPublicNoteBinding

class PublicNotesAdapter(
    private val onNoteClick: (PublicNote) -> Unit
) : ListAdapter<PublicNote, PublicNotesAdapter.ViewHolder>(Diff) {

    inner class ViewHolder(private val binding: ItemPublicNoteBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(note: PublicNote) {
            binding.txtPublicTitle.text = note.title.ifBlank { "(Başlıksız anı)" }
            binding.txtPublicDescription.text = note.description
            com.example.geonote.ui.notes.CoverImages.bindThumb(binding.imgThumb, note.thumb)
            // Göreli tarih sadece arayüz katmanında hesaplanır
            val relative = com.example.geonote.util.relativeTimeTr(note.timestamp, System.currentTimeMillis())
            binding.txtPublicOwner.text = "👤 ${note.ownerName} · $relative"
            binding.txtPublicHelpful.text = "👍 ${note.helpfulCount}"
            binding.root.setOnClickListener { onNoteClick(note) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ItemPublicNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

    private object Diff : DiffUtil.ItemCallback<PublicNote>() {
        override fun areItemsTheSame(old: PublicNote, new: PublicNote) = old.id == new.id
        override fun areContentsTheSame(old: PublicNote, new: PublicNote) = old == new
    }
}
