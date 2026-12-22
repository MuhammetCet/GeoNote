package com.example.geonote.data.datasource.remote

import android.util.Base64
import android.util.Log
import com.example.geonote.data.model.NoteNetwork
import com.google.firebase.firestore.DocumentReference
import kotlinx.coroutines.CancellationException
import com.google.firebase.auth.FirebaseAuth
import com.example.geonote.data.model.toOwnerWriteMap
import com.google.firebase.firestore.SetOptions
import dagger.Lazy
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

// Firestore (FirestoreProvider ile kullanım anında) ve FirebaseAuth (dagger.Lazy) ilk kullanımda alınır. Firebase'e
// ulaşılamazsa oluşan hata GeoNoteRepositoryImpl içindeki try/catch'e düşer ve not
// isSynced=false olarak yerelde kalır; sonraki senkronizasyonda tekrar denenir.
class RemoteDataSourceImpl @Inject constructor(
    private val fireStore: FirestoreProvider,
    private val auth: Lazy<FirebaseAuth>
) : RemoteDataSource {

        private val notesCollection get() = fireStore.get().collection("notes")//sabit değişken

    // Artık anonim giriş yok: Firestore kuralları giriş yapmış (e-posta ile) kullanıcı ister.
    private fun ensureSignedIn() {
        val user = auth.get().currentUser
        if (user == null || user.isAnonymous) {
            throw IllegalStateException("Oturum yok")
        }
    }

    override suspend fun addNoteToFireBase(note: NoteNetwork, cover: CoverChange) {
        ensureSignedIn()
        val noteRef = notesCollection.document(note.id)
        val batch = fireStore.get().batch()
        // merge + owner map: helpfulCount gibi sunucu alanları ezilmez
        batch.set(noteRef, note.toOwnerWriteMap(), SetOptions.merge())
        when (cover) {
            CoverChange.Keep -> Unit
            CoverChange.Delete -> batch.delete(noteRef.coverDocument())
            is CoverChange.Put -> batch.set(
                noteRef.coverDocument(),
                mapOf("data" to Base64.encodeToString(cover.jpeg, Base64.NO_WRAP), "ownerId" to note.ownerId)
            )
        }
        batch.commit().await()
    }

    override suspend fun getCover(noteId: String): ByteArray? = try {
        ensureSignedIn()
        notesCollection.document(noteId).coverDocument().get().await()
            .getString("data")?.let { Base64.decode(it, Base64.DEFAULT) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("RemoteDataSource", "Fotoğraf okunamadı: ${e.message}")
        null
    }

    override suspend fun deleteFromFireBase(note: String, hadPhoto: Boolean) {
        ensureSignedIn()
        val noteRef = notesCollection.document(note)
        val batch = fireStore.get().batch()
        batch.delete(noteRef)
        if (hadPhoto) batch.delete(noteRef.coverDocument())
        batch.commit().await()
    }

    private fun DocumentReference.coverDocument() = collection("media").document("cover")

    override suspend fun getMyNotes(ownerId: String): MyNotes {
        ensureSignedIn()
        val snapshot = notesCollection.whereEqualTo("ownerId", ownerId).get().await()
        return MyNotes(snapshot.toObjects(NoteNetwork::class.java), !snapshot.metadata.isFromCache)
    }

    override suspend fun clearLocalCache() = fireStore.terminateAndClearCache()
}
