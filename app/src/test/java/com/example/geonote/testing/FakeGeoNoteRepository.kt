package com.example.geonote.testing

import com.example.geonote.data.model.NoteEntity
import com.example.geonote.data.repository.GeoNoteRepository
import com.example.geonote.data.repository.PhotoChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

// ViewModel testleri için: sadece onLoggedIn çağrılarını sayar
class FakeGeoNoteRepository : GeoNoteRepository {
    var onLoggedInCalls = 0
    val inserted = mutableListOf<NoteEntity>()
    val notesById = mutableMapOf<String, NoteEntity>()

    override suspend fun onLoggedIn() { onLoggedInCalls++ }
    var unsynced = 0
    var signOutCalls = 0
    override suspend fun unsyncedCount(): Int = unsynced
    override suspend fun signOut() { signOutCalls++ }
    var insertResult: Result<Unit> = Result.success(Unit)
    val photoChanges = mutableListOf<PhotoChange>()
    override suspend fun insertNote(note: NoteEntity, photo: PhotoChange): Result<Unit> { inserted.add(note); photoChanges.add(photo); return insertResult }
    var cover: ByteArray? = null
    override suspend fun loadCover(noteId: String): ByteArray? = cover
    override suspend fun deleteNote(note: NoteEntity) {}
    var allNotes: List<NoteEntity> = emptyList()
    var allNotesError: Exception? = null
    override fun getAllNotes(): Flow<List<NoteEntity>> =
        allNotesError?.let { e -> kotlinx.coroutines.flow.flow<List<NoteEntity>> { throw e } } ?: flowOf(allNotes)
    var syncCalls = 0
    override suspend fun syncUsyncedNotes() { syncCalls++ }
    override suspend fun getNoteById(id: String): NoteEntity? = notesById[id]
}
