package com.example.geonote.ui.notes

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.example.geonote.databinding.ItemJournalFooterBinding

// Listenin son öğesi: anı defteri görseli. Yüksekliği NotesFragment tarafından, kartların altında
// kalan boşluğa göre verilir; böylece anı eklendikçe küçülür, çok anı olunca listenin sonunda kalır.
class JournalFooterAdapter : RecyclerView.Adapter<JournalFooterAdapter.Holder>() {

    var height: Int = 0
        private set
    private var empty = true
    private var showSubtitle = true

    fun update(newHeight: Int, notesEmpty: Boolean, subtitleVisible: Boolean) {
        if (newHeight == height && notesEmpty == empty && subtitleVisible == showSubtitle) return
        height = newHeight
        empty = notesEmpty
        showSubtitle = subtitleVisible
        notifyItemChanged(0)
    }

    override fun getItemCount() = 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemJournalFooterBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val b = holder.binding
        b.root.layoutParams = b.root.layoutParams.apply { this.height = this@JournalFooterAdapter.height }
        b.txtIllustrationTitle.text = if (empty) "Günlüğün seni bekliyor" else "Her yolculuk yeni bir sayfa"
        b.txtIllustrationSubtitle.text =
            if (empty) "İlk anını eklemek için ＋'ya dokun" else "Yeni bir anı ekle, defterin dolsun"
        b.txtIllustrationSubtitle.isVisible = showSubtitle
    }

    class Holder(val binding: ItemJournalFooterBinding) : RecyclerView.ViewHolder(binding.root)
}
