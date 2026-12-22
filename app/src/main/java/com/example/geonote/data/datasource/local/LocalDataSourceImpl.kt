package com.example.geonote.data.datasource.local

import com.example.geonote.data.local.GeoNoteDao
import com.example.geonote.data.model.NoteEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class LocalDataSourceImpl @Inject constructor(private val geoNoteDao: GeoNoteDao) : LocalDataSource {
    override suspend fun insertNote(note: NoteEntity) {
        geoNoteDao.insertNote(note)
    }

    override suspend fun deleteNote(note: NoteEntity) {
        geoNoteDao.deleteNote(note)
    }

    override suspend fun updateSyncStatus(noteId: String) {
        geoNoteDao.updateSyncStatus(noteId)
    }

    override suspend fun markSyncedIfUnchanged(note: NoteEntity): Int =
        geoNoteDao.markSyncedIfUnchanged(
            note.id, note.title, note.description, note.isPublic, note.latitude, note.longitude, note.photoVersion
        )

    override suspend fun getNoteById(id: String): NoteEntity? {
        return geoNoteDao.getNoteById(id)
    }

    override fun getNotesByOwner(ownerId: String): Flow<List<NoteEntity>> {
        return geoNoteDao.getNotesByOwner(ownerId)
    }

    override suspend fun getUnsyncedNotesByOwner(ownerId: String): List<NoteEntity> {
        return geoNoteDao.getUnsyncedNotesByOwner(ownerId)
    }

    override suspend fun claimOrphanNotes(ownerId: String) {
        geoNoteDao.claimOrphanNotes(ownerId)
    }

    override suspend fun countUnsynced(ownerId: String): Int {
        return geoNoteDao.countUnsynced(ownerId)
    }

    override suspend fun getSyncedIds(ownerId: String): List<String> = geoNoteDao.getSyncedIds(ownerId)

    override suspend fun updateIfSynced(note: NoteEntity): Int = geoNoteDao.updateIfSynced(
        note.id, note.title, note.description, note.latitude, note.longitude,
        note.timestamp, note.isPublic, note.thumb, note.photoVersion, note.review
    )

    override suspend fun setReview(id: String, review: String) = geoNoteDao.setReview(id, review)

    override suspend fun deleteIfSynced(id: String): Int = geoNoteDao.deleteIfSynced(id)

    override suspend fun deleteAllNotes() {
        geoNoteDao.deleteAllNotes()
    }
}