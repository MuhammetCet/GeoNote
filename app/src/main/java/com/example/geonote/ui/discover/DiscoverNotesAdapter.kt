package com.example.geonote.ui.discover

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.geonote.data.model.PublicNote
import com.example.geonote.databinding.ItemDiscoverNoteBinding

// Liste öğesi: not + harita merkezinden uzaklık (metre)
data class PublicNoteItem(val note: PublicNote, val distanceMeters: Double?)

class DiscoverNotesAdapter(
    private val onNoteClick: (PublicNote) -> Unit,
    private val onShowOnMap: (PublicNote) -> Unit
) : ListAdapter<PublicNoteItem, DiscoverNotesAdapter.ViewHolder>(Diff) {

    private var highlightedId: String? = null

    fun setHighlight(noteId: String?) {
        if (highlightedId == noteId) return
        val old = highlightedId
        highlightedId = noteId
        for (id in listOfNotNull(old, noteId)) {
            val index = currentList.indexOfFirst { it.note.id == id }
            if (index >= 0) notifyItemChanged(index, PAYLOAD_HIGHLIGHT)
        }
    }

    fun positionOf(noteId: String): Int = currentList.indexOfFirst { it.note.id == noteId }

    inner class ViewHolder(private val binding: ItemDiscoverNoteBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: PublicNoteItem) {
            val note = item.note
            binding.txtPublicTitle.text = note.title.ifBlank { "(Başlıksız anı)" }
            binding.txtPublicDescription.text = note.description
            com.example.geonote.ui.notes.CoverImages.bindThumb(binding.imgThumb, note.thumb)
            binding.txtPublicAvatar.text = note.ownerName.trim().take(1).uppercase()
            binding.txtPublicOwner.text = note.ownerName
            // Göreli tarih sadece arayüz katmanında hesaplanır
            binding.txtPublicTime.text = com.example.geonote.util.relativeTimeTr(note.timestamp, System.currentTimeMillis())
            binding.txtPublicHelpful.text = "👍 ${note.helpfulCount}"
            binding.txtPublicUnhelpful.text = "👎 ${note.unhelpfulCount}"
            val distance = item.distanceMeters
            binding.txtPublicDistance.visibility =
                if (distance == null) android.view.View.GONE else android.view.View.VISIBLE
            if (distance != null) binding.txtPublicDistance.text = "📍 ${formatDistance(distance)}"
            binding.root.setOnClickListener { onNoteClick(note) }
            binding.btnShowOnMap.setOnClickListener { onShowOnMap(note) }
            applyHighlight(note.id)
        }

        fun applyHighlight(noteId: String) {
            val on = noteId == highlightedId
            binding.cardPublicNote.strokeWidth =
                if (on) (2 * binding.root.resources.displayMetrics.density).toInt() else 0
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ItemDiscoverNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_HIGHLIGHT)) holder.applyHighlight(getItem(position).note.id)
        else super.onBindViewHolder(holder, position, payloads)
    }

    private object Diff : DiffUtil.ItemCallback<PublicNoteItem>() {
        override fun areItemsTheSame(old: PublicNoteItem, new: PublicNoteItem) = old.note.id == new.note.id
        override fun areContentsTheSame(old: PublicNoteItem, new: PublicNoteItem) = old == new
    }

    private companion object {
        const val PAYLOAD_HIGHLIGHT = "highlight"
    }
}
