package com.example.geonote.testing

import com.example.geonote.data.datasource.local.LocalDataSource
import com.example.geonote.data.model.NoteEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeLocalDataSource : LocalDataSource {
    val notes = MutableStateFlow<List<NoteEntity>>(emptyList())

    override suspend fun insertNote(note: NoteEntity) {
        notes.value = notes.value.filter { it.id != note.id } + note
    }

    override suspend fun deleteNote(note: NoteEntity) {
        notes.value = notes.value.filter { it.id != note.id }
    }


    override suspend fun updateSyncStatus(noteId: String) {
        notes.value = notes.value.map { if (it.id == noteId) it.copy(isSynced = true) else it }
    }

    override suspend fun markSyncedIfUnchanged(note: NoteEntity): Int {
        var n = 0
        notes.value = notes.value.map {
            if (it.id == note.id && it.title == note.title && it.description == note.description &&
                it.isPublic == note.isPublic && it.latitude == note.latitude && it.longitude == note.longitude && it.photoVersion == note.photoVersion
            ) { n++; it.copy(isSynced = true) } else it
        }
        return n
    }

    override suspend fun getNoteById(id: String): NoteEntity? = notes.value.firstOrNull { it.id == id }
    override fun getNotesByOwner(ownerId: String): Flow<List<NoteEntity>> =
        notes.map { list -> list.filter { it.ownerId == ownerId } }

    override suspend fun getUnsyncedNotesByOwner(ownerId: String): List<NoteEntity> =
        notes.value.filter { !it.isSynced && it.ownerId == ownerId }

    override suspend fun claimOrphanNotes(ownerId: String) {
        notes.value = notes.value.map { if (it.ownerId.isEmpty()) it.copy(ownerId = ownerId) else it }
    }

    override suspend fun countUnsynced(ownerId: String): Int = getUnsyncedNotesByOwner(ownerId).size
    override suspend fun getSyncedIds(ownerId: String) =
        notes.value.filter { it.isSynced && it.ownerId == ownerId }.map { it.id }
    override suspend fun updateIfSynced(note: NoteEntity): Int {
        if (getNoteById(note.id)?.isSynced != true) return 0
        insertNote(note.copy(isSynced = true)); return 1
    }
    override suspend fun setReview(id: String, review: String) {
        notes.value = notes.value.map { if (it.id == id) it.copy(review = review) else it }
    }
    override suspend fun deleteIfSynced(id: String): Int {
        val old = getNoteById(id)?.takeIf { it.isSynced } ?: return 0
        deleteNote(old); return 1
    }
    override suspend fun deleteAllNotes() { notes.value = emptyList() }
}
