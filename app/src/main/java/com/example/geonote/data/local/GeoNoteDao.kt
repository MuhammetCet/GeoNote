package com.example.geonote.data.local

import android.provider.ContactsContract
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.geonote.data.model.NoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GeoNoteDao {
//Not Ekleme ve Güncelleme
@Insert(onConflict = OnConflictStrategy.REPLACE)
suspend fun insertNote(note : NoteEntity)

//Not Silme
@Delete
suspend fun deleteNote(note : NoteEntity)

@Query("UPDATE notes_table SET isSynced = 1 WHERE id = :noteId")//senkronize güncelleme firebaseye giden veriyi roomdaki notunu evet yapar
suspend fun updateSyncStatus(noteId: String)

    // Yükleme sonrası: satır yüklenen halinden değişmediyse senkron işaretle (değiştiyse 0 döner)
    @Query("UPDATE notes_table SET isSynced = 1 WHERE id = :id AND title = :title AND description = :description AND isPublic = :isPublic AND latitude = :lat AND longitude = :lng AND photoVersion = :photoVersion")
    suspend fun markSyncedIfUnchanged(id: String, title: String, description: String, isPublic: Boolean, lat: Double, lng: Double, photoVersion: Long): Int

    @Query("SELECT * FROM notes_table WHERE id = :noteId")
    suspend fun getNoteById(noteId: String): NoteEntity?

    @Query("SELECT * FROM notes_table WHERE ownerId = :ownerId ORDER BY timestamp DESC")
    fun getNotesByOwner(ownerId: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes_table WHERE ownerId = :ownerId AND isSynced = 0")
    suspend fun getUnsyncedNotesByOwner(ownerId: String): List<NoteEntity>

    @Query("UPDATE notes_table SET ownerId = :ownerId, isSynced = 0 WHERE ownerId = ''")
    suspend fun claimOrphanNotes(ownerId: String)

    @Query("SELECT COUNT(*) FROM notes_table WHERE ownerId = :ownerId AND isSynced = 0")
    suspend fun countUnsynced(ownerId: String): Int

    @Query("DELETE FROM notes_table")
    suspend fun deleteAllNotes()

    @Query("SELECT id FROM notes_table WHERE ownerId = :ownerId AND isSynced = 1")
    suspend fun getSyncedIds(ownerId: String): List<String>

    // Koşul ve yazma tek sorguda: bu sırada telefonda düzenlenen (isSynced = 0) anının üstüne yazılmaz
    @Query(
        "UPDATE notes_table SET title = :title, description = :description, latitude = :latitude, " +
            "longitude = :longitude, timestamp = :timestamp, isPublic = :isPublic, thumb = :thumb, " +
            "photoVersion = :photoVersion, review = :review WHERE id = :id AND isSynced = 1"
    )
    suspend fun updateIfSynced(
        id: String, title: String, description: String, latitude: Double, longitude: Double,
        timestamp: Long, isPublic: Boolean, thumb: String, photoVersion: Long, review: String
    ): Int

    @Query("UPDATE notes_table SET review = :review WHERE id = :id")
    suspend fun setReview(id: String, review: String)

    @Query("DELETE FROM notes_table WHERE id = :id AND isSynced = 1")
    suspend fun deleteIfSynced(id: String): Int
}
