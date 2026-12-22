package com.example.geonote.data.repository

import android.util.Log
import com.example.geonote.data.datasource.remote.FirestoreProvider
import com.example.geonote.data.model.NoteNetwork
import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.model.toPublicNote
import com.example.geonote.data.moderation.Visibility
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

// Yönetim ekranında bekleyen bir iş
sealed class ModerationItem {
    abstract val key: String

    data class PendingNote(val note: PublicNote) : ModerationItem() {
        override val key get() = "note:${note.id}"
    }
    data class PendingName(val uid: String, val name: String) : ModerationItem() {
        override val key get() = "name:$uid"
    }
    data class ReportedNote(val note: PublicNote, val reasons: List<String>, val reportIds: List<String>) : ModerationItem() {
        override val key get() = "rnote:${note.id}"
    }
    data class ReportedUser(val uid: String, val name: String, val reasons: List<String>, val reportIds: List<String>) : ModerationItem() {
        override val key get() = "ruser:$uid"
    }
}

// Yalnız admins/<uid> belgesi olan hesapta çalışır; asıl denetim Firestore kurallarındadır.
interface ModerationRepository {
    suspend fun isAdmin(): Boolean
    suspend fun queue(): Result<List<ModerationItem>>
    // Onayla: anı yayınlanır / ad kabul edilir / şikâyet "sorun yok" diye kapanır
    suspend fun approve(item: ModerationItem): Result<Unit>
    // Reddet: anı yayından kalkar / ad reddedilir / şikâyet edilen kişinin paylaşımları durdurulur
    suspend fun reject(item: ModerationItem): Result<Unit>
}

class ModerationRepositoryImpl @Inject constructor(
    private val fireStore: FirestoreProvider,
    private val authRepository: AuthRepository
) : ModerationRepository {

    private val db get() = fireStore.get()
    private val notes get() = db.collection("notes")
    private val users get() = db.collection("users")
    private val reports get() = db.collection("reports")

    override suspend fun isAdmin(): Boolean {
        val uid = authRepository.currentUserId ?: return false
        return run { db.collection("admins").document(uid).get().await().exists() }.getOrDefault(false)
    }

    // Sunucudan okunur: önbellekteki eski kuyruk gösterilmesin
    override suspend fun queue(): Result<List<ModerationItem>> = run {
        val pendingNotes = notes.whereEqualTo("visibility", Visibility.PENDING).limit(PAGE).get(Source.SERVER).await()
            .documents.mapNotNull { it.toNote() }.sortedBy { it.timestamp }
            .map { ModerationItem.PendingNote(it) }
        val pendingNames = users.whereEqualTo("nameStatus", "pending").limit(PAGE).get(Source.SERVER).await()
            .documents.map { ModerationItem.PendingName(it.id, it.getString("displayName").orEmpty()) }
        val open = reports.orderBy("createdAt", Query.Direction.DESCENDING).limit(PAGE).get(Source.SERVER).await().documents
        val reported = open.groupBy { it.getString("noteId") to it.getString("userId") }.mapNotNull { (target, docs) ->
            val reasons = docs.mapNotNull { it.getString("reason") }
            val ids = docs.map { it.id }
            val (noteId, userId) = target
            val item = if (noteId != null) {
                notes.document(noteId).get(Source.SERVER).await().toNote()?.takeIf { it.isPublic }
                    ?.let { ModerationItem.ReportedNote(it, reasons, ids) }
            } else if (userId != null) {
                users.document(userId).get(Source.SERVER).await().takeIf { it.exists() }
                    ?.let { ModerationItem.ReportedUser(userId, it.getString("displayName").orEmpty(), reasons, ids) }
            } else null
            // Silinmiş/artık yayında olmayan içeriğin şikâyeti kendiliğinden kapanır
            if (item == null) closeReports(ids)
            item
        }
        reported + pendingNotes + pendingNames
    }

    override suspend fun approve(item: ModerationItem): Result<Unit> = run {
        when (item) {
            is ModerationItem.PendingNote -> setVisibility(item.note.id, Visibility.PUBLIC)
            is ModerationItem.PendingName -> setNameStatus(item.uid, "approved")
            is ModerationItem.ReportedNote -> closeReports(item.reportIds)
            is ModerationItem.ReportedUser -> closeReports(item.reportIds)
        }
    }

    override suspend fun reject(item: ModerationItem): Result<Unit> = run {
        when (item) {
            is ModerationItem.PendingNote -> setVisibility(item.note.id, Visibility.REJECTED)
            is ModerationItem.PendingName -> setNameStatus(item.uid, "rejected")
            is ModerationItem.ReportedNote -> {
                setVisibility(item.note.id, Visibility.REJECTED)
                closeReports(item.reportIds)
            }
            is ModerationItem.ReportedUser -> {
                // Bundan sonraki paylaşımları onaya düşer, yayındakiler kalkar
                setNameStatus(item.uid, "rejected")
                val published = notes.whereEqualTo("ownerId", item.uid)
                    .whereEqualTo("visibility", Visibility.PUBLIC).get(Source.SERVER).await().documents
                published.chunked(BATCH).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.update(it.reference, "visibility", Visibility.REJECTED) }
                    batch.commit().await()
                }
                closeReports(item.reportIds)
            }
        }
    }

    private suspend fun setVisibility(noteId: String, value: String) {
        notes.document(noteId).update("visibility", value).await()
    }

    private suspend fun setNameStatus(uid: String, value: String) {
        users.document(uid).update("nameStatus", value).await()
    }

    private suspend fun closeReports(ids: List<String>) {
        val batch = db.batch()
        ids.forEach { batch.delete(reports.document(it)) }
        batch.commit().await()
    }

    private fun DocumentSnapshot.toNote(): PublicNote? = try {
        toObject(NoteNetwork::class.java)?.copy(id = id)?.toPublicNote()
    } catch (e: Exception) {
        Log.w(TAG, "Bozuk anı atlandı: ${e.message}")
        null
    }

    private suspend fun <T> run(block: suspend () -> T): Result<T> = try {
        Result.success(withTimeout(TIMEOUT_MS) { block() })
    } catch (e: TimeoutCancellationException) {
        Result.failure(e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Yönetim işlemi başarısız: ${e.message}")
        Result.failure(e)
    }

    private companion object {
        const val TAG = "Moderation"
        const val PAGE = 50L
        const val BATCH = 400
        const val TIMEOUT_MS = 20_000L
    }
}
