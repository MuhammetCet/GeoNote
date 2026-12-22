package com.example.geonote.data.moderation

// Buluttaki "visibility" değerleri
object Visibility {
    const val PRIVATE = "private"
    const val PUBLIC = "public"
    const val PENDING = "pending"   // yönetici onayı bekliyor; sahibi ve yönetici dışında kimse göremez
    const val REJECTED = "rejected" // yayından kaldırıldı; yalnız sahibi görür
}

// Anının telefondaki inceleme durumu (NoteEntity.review)
object ReviewState {
    const val NONE = ""
    const val PENDING = "pending"
    const val REJECTED = "rejected"
    const val APPROVED = "approved" // şüpheli metin onaylandı; metin değişmedikçe yeniden sorulmaz
}
