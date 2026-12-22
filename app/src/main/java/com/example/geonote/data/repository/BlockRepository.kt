package com.example.geonote.data.repository

import android.util.Log
import com.example.geonote.data.datasource.remote.FirestoreProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

data class BlockedUser(val uid: String, val name: String)

// Engellenen kullanıcılar: users/{uid}/blocked/{engellenenUid}. Listeyi yalnız sahibi okuyabilir;
// engellenen kişiye bildirim gitmez. Aynı anda users/{engellenen}/blockedBy/{uid} yazılır: engellenen
// kişinin uygulaması da engelleyenin anılarını göstermez (iki yönlü).
interface BlockRepository {
    val blocked: StateFlow<List<BlockedUser>>

    // Beni engelleyenlerin kimlikleri (arayüzde söylenmez, yalnız anıları gizlenir)
    val blockedBy: StateFlow<Set<String>>

    // Oturumdaki kullanıcının listesini (henüz yüklenmediyse) getirir; hata fırlatmaz
    suspend fun ensureLoaded()
    suspend fun block(uid: String, name: String): Result<Unit>
    suspend fun unblock(uid: String): Result<Unit>
}

class BlockRepositoryImpl @Inject constructor(
    private val fireStore: FirestoreProvider,
    private val authRepository: AuthRepository
) : BlockRepository {

    private val _blocked = MutableStateFlow<List<BlockedUser>>(emptyList())
    override val blocked: StateFlow<List<BlockedUser>> = _blocked.asStateFlow()

    private val _blockedBy = MutableStateFlow<Set<String>>(emptySet())
    override val blockedBy: StateFlow<Set<String>> = _blockedBy.asStateFlow()
    private var blockedByReadAt = 0L

    // Depo süreç boyunca yaşar: liste hangi hesaba ait, hesap değişince eskisi sızmasın
    private var owner: String? = null
    private var loaded = false
    private val mutex = Mutex()

    private fun collection(uid: String) =
        fireStore.get().collection("users").document(uid).collection("blocked")

    override suspend fun ensureLoaded() = mutex.withLock {
        val uid = authRepository.currentUserId
        switchOwner(uid)
        if (uid == null) return@withLock
        refreshBlockedBy(uid)
        if (loaded) return@withLock
        try {
            val snap = withTimeout(READ_TIMEOUT_MS) { collection(uid).get().await() }
            _blocked.value = snap.documents.map { BlockedUser(it.id, it.getString("name").orEmpty()) }
            loaded = !snap.metadata.isFromCache // çevrimdışı okunduysa sonra yine dene
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Engel listesi zaman aşımı")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Engel listesi okunamadı: ${e.message}")
        }
    }

    // Başkası beni her an engelleyebilir: en fazla dakikada bir yeniden okunur
    private suspend fun refreshBlockedBy(uid: String) {
        if (System.currentTimeMillis() - blockedByReadAt < BLOCKED_BY_REFRESH_MS) return
        try {
            val snap = withTimeout(READ_TIMEOUT_MS) { mirror(uid).get().await() }
            _blockedBy.value = snap.documents.map { it.id }.toSet()
            if (!snap.metadata.isFromCache) blockedByReadAt = System.currentTimeMillis()
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Engelleyenler zaman aşımı")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Engelleyenler okunamadı: ${e.message}")
        }
    }

    private fun mirror(uid: String) =
        fireStore.get().collection("users").document(uid).collection("blockedBy")

    override suspend fun block(uid: String, name: String): Result<Unit> = write { me ->
        val data = mapOf("name" to name.take(MAX_NAME), "createdAt" to System.currentTimeMillis())
        val task = fireStore.get().batch()
            .set(collection(me).document(uid), data)
            .set(mirror(uid).document(me), mapOf("createdAt" to System.currentTimeMillis()))
            .commit()
        val apply = { _blocked.update { list -> list.filter { it.uid != uid } + BlockedUser(uid, name) } }
        task to apply
    }

    override suspend fun unblock(uid: String): Result<Unit> = write { me ->
        val task = fireStore.get().batch()
            .delete(collection(me).document(uid))
            .delete(mirror(uid).document(me))
            .commit()
        val apply = { _blocked.update { list -> list.filter { it.uid != uid } } }
        task to apply
    }

    // Çevrimdışıyken yazma kuyruğa alınır (zaman aşımı): kullanıcı açısından işlem tamamdır
    private suspend fun write(
        action: (String) -> Pair<com.google.android.gms.tasks.Task<Void>, () -> Unit>
    ): Result<Unit> = mutex.withLock {
        val me = authRepository.currentUserId
            ?: return@withLock Result.failure(IllegalStateException("Oturum yok"))
        switchOwner(me)
        try {
            val (task, apply) = action(me)
            try {
                withTimeout(WRITE_TIMEOUT_MS) { task.await() }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Bağlantı yok; engel değişikliği kuyrukta")
            }
            apply()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Engel değişikliği yazılamadı: ${e.message}")
            Result.failure(e)
        }
    }

    private fun switchOwner(uid: String?) {
        if (owner == uid) return
        owner = uid
        loaded = false
        _blocked.value = emptyList()
        _blockedBy.value = emptySet()
        blockedByReadAt = 0L
    }

    private companion object {
        const val TAG = "BlockRepository"
        const val BLOCKED_BY_REFRESH_MS = 60_000L
        const val READ_TIMEOUT_MS = 5_000L
        const val WRITE_TIMEOUT_MS = 5_000L
        const val MAX_NAME = 30
    }
}
