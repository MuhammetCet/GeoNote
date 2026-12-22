package com.example.geonote.data.repository

import android.util.Log
import com.example.geonote.data.model.NoteNetwork
import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.model.toPublicNote
import com.firebase.geofire.GeoFireUtils
import com.firebase.geofire.GeoLocation
import com.google.firebase.firestore.FieldValue
import com.example.geonote.data.datasource.remote.FirestoreProvider
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

class DiscoverRepositoryImpl @Inject constructor(
    private val fireStore: FirestoreProvider,
    private val authRepository: AuthRepository
) : DiscoverRepository {

    private val notes get() = fireStore.get().collection("notes")

    private fun QuerySnapshot.toPublicNotes(): List<PublicNote> =
        // Tek bozuk belge (örn. tipi yanlış alan) tüm listeyi düşürmesin: atla ve logla
        documents.mapSafely({ Log.w("DiscoverMapping", "Bozuk not atlandı: ${it.message}") }) { doc ->
            // Belge kimliği esas alınır; saklanan id boş olabilir
            doc.toObject(NoteNetwork::class.java)?.copy(id = doc.id)?.toPublicNote()
        }

    // "Index gerekiyor" hatasının mesajı konsol bağlantısını içerir; olduğu gibi logla.
    private fun logError(e: Exception) {
        if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION) {
            Log.e("DiscoverIndex", e.message ?: "")
        } else {
            Log.e("DiscoverError", e.message ?: "", e)
        }
    }

    // Dizin eksikse NotReady; diğer hatalar olduğu gibi kalır
    private fun Exception.toDiscoverError(): Exception =
        if (this is FirebaseFirestoreException && code == FirebaseFirestoreException.Code.FAILED_PRECONDITION)
            DiscoverError.NotReady
        else this

    override suspend fun notesInArea(
        centerLat: Double,
        centerLng: Double,
        radiusMeters: Double
    ): Result<List<PublicNote>> = try {
        val center = GeoLocation(centerLat, centerLng)
        val bounds = GeoFireUtils.getGeoHashQueryBounds(center, radiusMeters)
        // Her geohash aralığı için sorgu eşzamanlı atılır
        val snapshots = coroutineScope {
            bounds.map { b ->
                async {
                    notes.whereEqualTo("visibility", "public")
                        .orderBy("geohash")
                        .startAt(b.startHash)
                        .endAt(b.endHash)
                        .limit(50)
                        .get().await()
                }
            }.awaitAll()
        }
        // Önbellekten gelen sonuç = internet yok; eski veriyi gerçek sonuç gibi gösterme
        if (snapshots.any { it.metadata.isFromCache }) throw DiscoverError.Offline
        // Her sınırın kendi limit'i var; kırpma, çekilen notlar içinden en yakın 50'yi tutar (spec §11)
        val result = mergeAreaResults(snapshots.map { it.toPublicNotes() }, centerLat, centerLng, radiusMeters)
        Result.success(result)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logError(e)
        Result.failure(e.toDiscoverError())
    }

    override suspend fun userPublicNotes(uid: String): Result<List<PublicNote>> = try {
        val snap = notes.whereEqualTo("ownerId", uid)
            .whereEqualTo("visibility", "public")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .get().await()
        if (snap.metadata.isFromCache) throw DiscoverError.Offline
        Result.success(snap.toPublicNotes())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logError(e)
        Result.failure(e.toDiscoverError())
    }

    override suspend fun cover(noteId: String): ByteArray? = try {
        notes.document(noteId).collection("media").document("cover").get().await()
            .getString("data")?.let { android.util.Base64.decode(it, android.util.Base64.DEFAULT) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logError(e)
        null
    }

    override suspend fun getNote(id: String): Result<PublicNote> = try {
        val doc = try {
            notes.document(id).get().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Çevrimdışı/sunucu yok: Keşfet'in gösterdiği anı önbellekte olabilir; yalnız izin hatası değilse dene
            if (e.isPermissionOrNotFound()) throw e
            notes.document(id).get(Source.CACHE).await().takeIf { it.exists() } ?: throw e
        }
        val note = try {
            doc.toObject(NoteNetwork::class.java)?.copy(id = doc.id)
        } catch (e: Exception) {
            Log.w("DiscoverMapping", "Bozuk not: ${e.message}")
            null // okunamayan not = kullanılamaz
        }
        if (note == null) Result.failure(Exception(GONE)) else Result.success(note.toPublicNote())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logError(e)
        // Kurallar başkasının yalnızca herkese açık notunu okutur; izin hatası = artık yok/gizli.
        // Ağ vb. diğer hatalar "silindi" diye gösterilmez.
        if (e.isPermissionOrNotFound()) Result.failure(Exception(GONE)) else Result.failure(Exception(LOAD_FAILED))
    }

    private fun Exception.isPermissionOrNotFound(): Boolean {
        val code = (this as? FirebaseFirestoreException)?.code
        return code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
            code == FirebaseFirestoreException.Code.NOT_FOUND
    }

    override suspend fun myVote(noteId: String): Result<Vote> {
        val uid = authRepository.currentUserId ?: return Result.success(Vote.NONE)
        return try {
            val noteRef = notes.document(noteId)
            Result.success(
                when {
                    noteRef.collection("helpful").document(uid).get().await().exists() -> Vote.HELPFUL
                    noteRef.collection("unhelpful").document(uid).get().await().exists() -> Vote.UNHELPFUL
                    else -> Vote.NONE
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(e)
            Result.failure(e)
        }
    }

    override suspend fun setHelpful(noteId: String, helpful: Boolean): Result<Unit> =
        setVote(noteId, "helpful", "helpfulCount", helpful)

    override suspend fun setUnhelpful(noteId: String, unhelpful: Boolean): Result<Unit> =
        setVote(noteId, "unhelpful", "unhelpfulCount", unhelpful)

    // Kurallar (spec §10) oy belgesi ve sayaç değişimini tek batch'te ister
    private suspend fun setVote(noteId: String, collection: String, counter: String, on: Boolean): Result<Unit> = try {
        val uid = authRepository.currentUserId ?: throw IllegalStateException("Oturum yok")
        val noteRef = notes.document(noteId)
        val voteRef = noteRef.collection(collection).document(uid)
        val batch = fireStore.get().batch()
        if (on) {
            batch.set(voteRef, mapOf("createdAt" to System.currentTimeMillis()))
            batch.update(noteRef, counter, FieldValue.increment(1))
        } else {
            batch.delete(voteRef)
            batch.update(noteRef, counter, FieldValue.increment(-1))
        }
        withTimeout(WRITE_TIMEOUT_MS) { batch.commit().await() }
        Result.success(Unit)
    } catch (e: TimeoutCancellationException) {
        // Çevrimdışıyken commit dönmez ama yazma kuyruğa alınmıştır
        Result.failure(DiscoverError.Queued)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logError(e)
        Result.failure(e)
    }

    // Kimlik "<noteId>_<uid>" / "user_<uid>_<uid>": aynı kullanıcı aynı şeyi bir kez bildirebilir
    // (kurallar ikinciyi reddeder)
    override suspend fun report(noteId: String, reason: String) =
        sendReport("${noteId}_", mapOf("noteId" to noteId, "reason" to reason))

    override suspend fun reportUser(uid: String, reason: String) =
        sendReport("user_${uid}_", mapOf("userId" to uid, "reason" to reason))

    private suspend fun sendReport(idPrefix: String, fields: Map<String, Any>): Result<Unit> = try {
        val uid = authRepository.currentUserId ?: throw IllegalStateException("Oturum yok")
        val task = fireStore.get().collection("reports").document("$idPrefix$uid")
            .set(fields + mapOf("reporterId" to uid, "createdAt" to System.currentTimeMillis()))
        withTimeout(WRITE_TIMEOUT_MS) { task.await() }
        Result.success(Unit)
    } catch (e: TimeoutCancellationException) {
        Result.failure(DiscoverError.Queued)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logError(e)
        val code = (e as? FirebaseFirestoreException)?.code
        // Belge zaten varsa set() güncelleme sayılır ve kurallarca reddedilir
        if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
            code == FirebaseFirestoreException.Code.ALREADY_EXISTS
        ) Result.failure(DiscoverError.AlreadyReported) else Result.failure(e)
    }

    private companion object {
        const val WRITE_TIMEOUT_MS = 10_000L
        const val GONE = "Bu anı artık mevcut değil."
        const val LOAD_FAILED = "Anı yüklenemedi. İnternet bağlantını kontrol et."
    }
}
