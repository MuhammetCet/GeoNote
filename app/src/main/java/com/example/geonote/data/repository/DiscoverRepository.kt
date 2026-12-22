package com.example.geonote.data.repository

import com.example.geonote.data.model.PublicNote

// Kullanıcının bir nota verdiği oy (birbirini dışlar)
enum class Vote { NONE, HELPFUL, UNHELPFUL }

interface DiscoverRepository {
    suspend fun notesInArea(centerLat: Double, centerLng: Double, radiusMeters: Double): Result<List<PublicNote>>
    suspend fun userPublicNotes(uid: String): Result<List<PublicNote>>
    // Anının tam kapak fotoğrafı (çevrimdışıyken Firestore önbelleği); yoksa/okunamazsa null
    suspend fun cover(noteId: String): ByteArray?

    suspend fun getNote(id: String): Result<PublicNote>
    // Hata = sunucudan okunamadı (NONE sayılmaz; arayüz önceki durumu korusun)
    suspend fun myVote(noteId: String): Result<Vote>
    suspend fun setHelpful(noteId: String, helpful: Boolean): Result<Unit>
    suspend fun setUnhelpful(noteId: String, unhelpful: Boolean): Result<Unit>
    suspend fun report(noteId: String, reason: String): Result<Unit>
    suspend fun reportUser(uid: String, reason: String): Result<Unit>
}
