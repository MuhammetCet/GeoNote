package com.example.geonote.data.repository

import com.example.geonote.data.model.NoteEntity
import kotlinx.coroutines.flow.Flow

interface GeoNoteRepository {


    suspend fun insertNote(note: NoteEntity, photo: PhotoChange = PhotoChange.Keep): Result<Unit>

    // Kendi anımın tam fotoğrafı: telefondaki dosya, yoksa buluttan indirilir; hiçbiri yoksa null
    suspend fun loadCover(noteId: String): ByteArray?

    suspend fun deleteNote(note : NoteEntity)

    fun getAllNotes(): Flow<List<NoteEntity>>

    suspend fun syncUsyncedNotes ()
    suspend fun getNoteById(id: String): NoteEntity?

    // Giriş sonrası: sahipsiz notları üstlen, sonra bulutla eşitle
    suspend fun onLoggedIn()

    // Henüz buluta gönderilmemiş (kullanıcıya ait) not sayısı
    suspend fun unsyncedCount(): Int

    // Yerel notları temizler ve oturumu kapatır
    suspend fun signOut()


}

// Kaydederken kapak fotoğrafında yapılan değişiklik
sealed class PhotoChange {
    object Keep : PhotoChange()
    object Remove : PhotoChange()
    class Replace(val full: ByteArray, val thumb: String) : PhotoChange()
}
