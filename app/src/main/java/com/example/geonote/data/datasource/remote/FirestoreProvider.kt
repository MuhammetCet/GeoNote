package com.example.geonote.data.datasource.remote

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

// Firestore örneğini kullanım anında verir. Çıkışta örnek sonlandırılıp önbellek silinince
// getInstance() yenisini üretir; bu yüzden depolar örneği saklamamalı, her seferinde get() çağırmalı.
@Singleton
class FirestoreProvider @Inject constructor() {

    fun get(): FirebaseFirestore = FirebaseFirestore.getInstance()

    // Çıkışta: diskteki Firestore önbelleğini (diğer kullanıcıların profilleri, herkese açık notlar,
    // bekleyen yazmalar) siler. Hata olsa da çıkışı engellemez.
    suspend fun terminateAndClearCache() {
        try {
            withTimeoutOrNull(CLEAR_TIMEOUT_MS) {
                val db = get()
                db.terminate().await()
                db.clearPersistence().await()
            } ?: Log.w("FirestoreProvider", "Önbellek temizleme zaman aşımı")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("FirestoreProvider", "Firestore önbelleği temizlenemedi", e)
        }
    }

    private companion object {
        const val CLEAR_TIMEOUT_MS = 5_000L
    }
}
