package com.example.geonote.ui.notes

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.geonote.R
import com.example.geonote.data.model.NoteEntity
import com.example.geonote.databinding.ItemNoteBinding

class NotesAdapter(private val onNoteClick: (NoteEntity, View) -> Unit) : ListAdapter<NoteEntity, NotesAdapter.NoteCardHolder>(NoteDiffCallBack) {


    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NoteCardHolder {
        val binding = ItemNoteBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return NoteCardHolder(binding)
    }


    override fun onBindViewHolder(holder: NoteCardHolder, position: Int) {
        val currentNote = getItem(position)
        holder.bind(currentNote)
    }


    inner class NoteCardHolder(val binding: ItemNoteBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(note: NoteEntity) {
            binding.noteObejct =note
            CoverImages.bindThumb(binding.imgThumb, note.thumb)
            // Kart → detay paylaşılan öğe geçişi için her karta benzersiz ad
            binding.root.transitionName = "note_card_${note.id}"
            binding.root.setOnClickListener {
                onNoteClick(note, binding.root)
            }
            binding.executePendingBindings()
            // Görünürlük hapı: herkese açık = orman yeşili, özel = soluk gri (yalnız görsel)
            val ctx = binding.root.context
            val tint = if (note.isPublic) R.color.orman else R.color.soluk
            val pill = if (note.isPublic) R.drawable.bg_pill_orman else R.drawable.bg_pill
            binding.imgVisibility.imageTintList = ContextCompat.getColorStateList(ctx, tint)
            binding.pillVisibility.setBackgroundResource(pill)
        }
    }
 

    companion object NoteDiffCallBack : DiffUtil.ItemCallback<NoteEntity>() {
        override fun areItemsTheSame(
            oldItem: NoteEntity,
            newItem: NoteEntity
        ): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(
            oldItem: NoteEntity,
            newItem: NoteEntity
        ): Boolean {
            return oldItem == newItem
        }
    }
}