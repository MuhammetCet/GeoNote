package com.example.geonote.ui.discover

import com.example.geonote.data.model.PublicNote

sealed class PublicNoteState {
    object Loading : PublicNoteState()
    // canInteract = e-posta doğrulanmış && not benim değil
    data class Loaded(
        val note: PublicNote,
        val isMine: Boolean,
        val helpfulByMe: Boolean,
        val unhelpfulByMe: Boolean = false,
        val canInteract: Boolean,
        // true: oy durumu okunamadı (çevrimdışı); anı önbellekten gösterilir, oy/şikâyet kapalıdır
        val offline: Boolean = false
    ) : PublicNoteState()
    data class Error(val message: String) : PublicNoteState()
}
