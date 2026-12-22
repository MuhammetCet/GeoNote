package com.example.geonote.data.datasource.local

import com.example.geonote.data.model.NoteEntity
import kotlinx.coroutines.flow.Flow

interface LocalDataSource {

    suspend fun insertNote(note : NoteEntity)

    suspend fun deleteNote(note : NoteEntity)

    suspend fun updateSyncStatus(noteId: String)
    // Satır hâlâ `note` ile aynıysa senkron işaretler; etkilenen satır sayısını döner
    suspend fun markSyncedIfUnchanged(note: NoteEntity): Int
    suspend fun getNoteById(id: String): NoteEntity?

    fun getNotesByOwner(ownerId: String): Flow<List<NoteEntity>>

    suspend fun getUnsyncedNotesByOwner(ownerId: String): List<NoteEntity>

    suspend fun claimOrphanNotes(ownerId: String)

    suspend fun countUnsynced(ownerId: String): Int

    suspend fun getSyncedIds(ownerId: String): List<String>

    // Yalnız telefonda bekleyen değişikliği olmayan (senkron) anıyı günceller/siler; etkilenen satır sayısı
    suspend fun updateIfSynced(note: NoteEntity): Int
    suspend fun setReview(id: String, review: String)
    suspend fun deleteIfSynced(id: String): Int

    suspend fun deleteAllNotes()
}