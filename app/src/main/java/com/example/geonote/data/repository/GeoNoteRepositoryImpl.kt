package com.example.geonote.data.repository


import android.util.Log
import com.example.geonote.data.datasource.local.LocalDataSource
import com.example.geonote.data.datasource.remote.CoverChange
import com.example.geonote.data.datasource.remote.RemoteDataSource
import com.example.geonote.data.model.NoteEntity
import com.example.geonote.data.model.reviewOf
import com.example.geonote.data.model.toEntity
import com.example.geonote.data.model.toNetwork
import com.example.geonote.data.moderation.ContentFilter
import com.example.geonote.data.moderation.Verdict
import com.example.geonote.data.moderation.Visibility
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

class GeoNoteRepositoryImpl @Inject constructor(
    private val localDataSource: LocalDataSource,
    private val remoteDataSource: RemoteDataSource,
    private val authRepository: AuthRepository,
    private val coverStore: CoverStore
) : GeoNoteRepository {

    // Bu oturumda silinen notlar: indirme sürerken silinen bir not geri eklenmesin
    private val deletedIds = ConcurrentHashMap.newKeySet<String>()

    // Tüm senkron işleri (yükleme, indirme, giriş, çıkış) sırayla çalışır
    private val syncMutex = Mutex()

    // Çıkış başlayınca tamamlanır: süren yükleme/indirme beklemeden bırakılır
    @Volatile
    private var abortSignal = CompletableDeferred<Unit>()

    // Bir uzak işin sonucu: bitti / zaman aşımı (muhtemelen çevrimdışı) / çıkış yüzünden bırakıldı
    private sealed class Raced<out T> {
        class Done<T>(val value: T) : Raced<T>()
        object TimedOut : Raced<Nothing>()
        object Aborted : Raced<Nothing>()
    }

    private suspend fun <T> raced(timeoutMs: Long = UPLOAD_TIMEOUT_MS, block: suspend () -> T): Raced<T> {
        val signal = abortSignal
        if (signal.isCompleted) return Raced.Aborted
        return coroutineScope {
            val work = async { runCatching { block() } }
            val outcome = withTimeoutOrNull(timeoutMs) {
                select<Raced<T>> {
                    work.onAwait { Raced.Done(it.getOrThrow()) }
                    signal.onAwait { Raced.Aborted }
                }
            }
            work.cancel()
            outcome ?: Raced.TimedOut
        }
    }

    private enum class Upload { DONE, SKIPPED, TIMED_OUT, ABORTED }

    private companion object {
        // Çevrimdışıyken Firestore await'i sonsuz bekleyebilir; kilidi sonsuza dek tutmasın
        const val UPLOAD_TIMEOUT_MS = 15_000L
        // Fotoğraf ~400 KB: yavaş mobil internette 15 sn yetmez, anı sürekli baştan yüklenirdi
        const val PHOTO_UPLOAD_TIMEOUT_MS = 45_000L
    }

    override suspend fun insertNote(note: NoteEntity, photo: PhotoChange): Result<Unit> {
        // Önce locale (sahibiyle, senkronsuz) ekle, sonra göndermeyi dene
        // Oturum yoksa sahipsiz not eklenmez: sonraki hesaba sızabilir
        val uid = authRepository.currentUserId
        if (uid == null) {
            Log.w("SyncError", "Oturum yok, not eklenmedi.")
            return Result.failure(IllegalStateException("Oturum yok"))
        }
        // Dosya satırdan önce yazılır: eşzamanlı yükleme eski sürümle yeni dosyayı alırsa satır
        // senkron işaretlenmez, tekrar yüklenir
        val owned = applyPhoto(note, photo).copy(ownerId = uid, isSynced = false)
        localDataSource.insertNote(owned)
        syncMutex.withLock {
            try {
                val name = authRepository.myDisplayName() ?: return Result.success(Unit) // profil yoksa yükleme sonra
                uploadFresh(uid, owned.id, name)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("SyncError", "Not yüklenemedi: ${e.message}")
            }
        }
        return Result.success(Unit)
    }

    // Notu yüklemeden hemen önce Room'dan taze okur (eski kopya yüklenmesin); yükleme sonrası
    // yalnız satır değişmediyse senkron işaretler. Yükleme sırasında silindiyse uzaktan da siler.
    private suspend fun uploadFresh(uid: String, noteId: String, name: String): Upload {
        val fresh = localDataSource.getNoteById(noteId) ?: return Upload.SKIPPED
        if (fresh.isSynced || fresh.ownerId != uid) return Upload.SKIPPED
        // Fotoğrafa yalnız anının fotoğrafı varsa/olduysa dokunulur. Dosyası henüz indirilmemiş
        // fotoğraf buluttaki hâliyle kalır.
        val cover = when {
            fresh.thumb.isNotEmpty() -> coverStore.read(noteId)?.let { CoverChange.Put(it) } ?: CoverChange.Keep
            fresh.photoVersion > 0 -> CoverChange.Delete
            else -> CoverChange.Keep
        }
        val timeout = if (cover is CoverChange.Put) PHOTO_UPLOAD_TIMEOUT_MS else UPLOAD_TIMEOUT_MS
        // Şüpheli metin ya da onaysız kullanıcı adı: "pending" olarak gider, yönetici onaylayınca yayınlanır
        val network = fresh.toNetwork(name, authRepository.isMyNameApproved())
        when (raced(timeout) { remoteDataSource.addNoteToFireBase(network, cover) }) {
            is Raced.Done -> Unit
            Raced.TimedOut -> {
                Log.w("SyncError", "Yükleme zaman aşımı (${fresh.id}), sonra tekrar denenecek.")
                return Upload.TIMED_OUT
            }
            Raced.Aborted -> return Upload.ABORTED
        }
        if (localDataSource.markSyncedIfUnchanged(fresh) > 0) {
            val review = reviewOf(network.visibility, fresh.title, fresh.description)
            if (review != fresh.review) localDataSource.setReview(noteId, review)
        } else if (localDataSource.getNoteById(noteId) == null) {
            try {
                raced { remoteDataSource.deleteFromFireBase(noteId, fresh.hasHadPhoto()) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("SyncError", "Silinen not uzaktan silinemedi ($noteId): ${e.message}")
            }
        }
        return Upload.DONE
    }

    override suspend fun deleteNote(note: NoteEntity) {
        deletedIds.add(note.id)
        localDataSource.deleteNote(note)
        coverStore.delete(note.id)
        try {
            remoteDataSource.deleteFromFireBase(note.id, note.hasHadPhoto())
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("SyncError", "Not uzaktan silinemedi (${note.id}): ${e.message}")
        }
    }

    override fun getAllNotes(): Flow<List<NoteEntity>> {
val uid = authRepository.currentUserId ?: return flowOf(emptyList())
        return localDataSource.getNotesByOwner(uid)
    }

    override suspend fun syncUsyncedNotes() {
        syncMutex.withLock { syncLocked() }
    }

    // syncMutex tutulurken çağrılır
    private suspend fun syncLocked() {
        val uid = authRepository.currentUserId ?: return

        try {
            val unsent = localDataSource.getUnsyncedNotesByOwner(uid)
            if (unsent.isNotEmpty()) {
                // Ad yoksa (profil yok) yükleme atlanır; fırlatırsa aşağıda yakalanır
                val name = authRepository.myDisplayName()
                if (name != null) {
                    for (stale in unsent) {
                        // Tek notun hatası diğerlerini engellemesin
                        try {
                            val outcome = uploadFresh(uid, stale.id, name)
                            if (outcome == Upload.ABORTED) return
                            if (outcome == Upload.TIMED_OUT) {
                                // Muhtemelen çevrimdışı: her not için 15 sn beklemek yerine bırak
                                Log.w("SyncError", "Bağlantı yok gibi, senkronizasyon bırakıldı.")
                                return
                            }
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            Log.e("SyncError", "Not yüklenemedi (${stale.id}): ${e.message}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("SyncError", "Senkronizasyon başarısız oldu: ${e.message}")
        }

        // Yükleme başarısız olsa bile indirme ayrıca denenir
        downloadMissingNotes(uid)
    }

    override suspend fun onLoggedIn() {
        val uid = authRepository.currentUserId ?: return
        // NonCancellable içinde çağrılır: hata uygulamayı çökertmesin
        syncMutex.withLock {
            try {
                localDataSource.claimOrphanNotes(uid)
                syncLocked()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("SyncError", "Giriş sonrası senkronizasyon başarısız: ${e.message}")
            }
        }
    }

    override suspend fun unsyncedCount(): Int {
        val uid = authRepository.currentUserId ?: return 0
        return localDataSource.countUnsynced(uid)
    }

    override suspend fun signOut() {
        // Süren senkronizasyonu beklemeden bırak (çevrimdışıyken yükleme dakikalarca sürebilir)
        abortSignal.complete(Unit)
        syncMutex.withLock {
            try {
                // A'nın notları geri yazılmasın
                localDataSource.deleteAllNotes()
                coverStore.clear()
                authRepository.signOut()
                // Diskteki Firestore önbelleği de bir sonraki kullanıcıya kalmasın (hata çıkışı engellemez)
                remoteDataSource.clearLocalCache()
            } finally {
                abortSignal = CompletableDeferred()
            }
        }
    }

    // Buluttaki kendi anılarımı telefona yansıtır: eksikleri ekler, başka cihazda düzenlenen/silinenleri
    // günceller. Telefonda bekleyen değişikliği olan (isSynced = false) anıya hiç dokunmaz.
    private suspend fun downloadMissingNotes(uid: String) {
        try {
            // Sorgudan önce senkron olanlar: sunucu listesinde yoksa başka cihazda silinmiştir
            val syncedBefore = localDataSource.getSyncedIds(uid)
            val outcome = raced { remoteDataSource.getMyNotes(uid) }
            val (remoteNotes, fromServer) = (outcome as? Raced.Done)?.value ?: return
            for (remoteNote in remoteNotes) {
                // İndirme sürerken kullanıcı değiştiyse eski hesabın notu eklenmesin
                if (authRepository.currentUserId != uid) return
                if (remoteNote.id in deletedIds) continue
                val local = localDataSource.getNoteById(remoteNote.id)
                // Süzgeçten önce yayınlanmış yasaklı içerik: senkronsuz işaretlenir, sonraki yüklemede yayından kalkar
                val takeDown = remoteNote.visibility == Visibility.PUBLIC &&
                    ContentFilter.check(remoteNote.title, remoteNote.description) == Verdict.BANNED
                if (takeDown) {
                    if (local == null || local.isSynced) {
                        localDataSource.insertNote(remoteNote.toEntity(isSynced = false)
                            .copy(photoVersion = local?.photoVersion ?: if (remoteNote.thumb.isEmpty()) 0L else 1L))
                    }
                } else if (local == null) localDataSource.insertNote(remoteNote.toEntity(isSynced = true))
                else if (local.isSynced && fromServer) refreshFromCloud(local, remoteNote.toEntity(isSynced = true))
            }
            if (!fromServer) return
            val remoteIds = remoteNotes.map { it.id }.toSet()
            for (id in syncedBefore) {
                if (authRepository.currentUserId != uid) return
                if (id !in remoteIds && localDataSource.deleteIfSynced(id) > 0) coverStore.delete(id)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("SyncError", "Buluttan indirme başarısız oldu: ${e.message}")
        }
    }

    private suspend fun refreshFromCloud(local: NoteEntity, remote: NoteEntity) {
        val photoChanged = remote.thumb != local.thumb
        // Sürüm yalnız fotoğraf değiştiyse artar; aynıysa telefondaki sürüm korunur
        val updated = remote.copy(photoVersion = if (photoChanged) local.photoVersion + 1 else local.photoVersion)
        if (updated == local) return
        // Eski tam fotoğraf silinir; yenisi anı açılınca indirilir
        if (localDataSource.updateIfSynced(updated) > 0 && photoChanged) coverStore.delete(local.id)
    }

    private suspend fun applyPhoto(note: NoteEntity, photo: PhotoChange): NoteEntity = try {
        when (photo) {
            PhotoChange.Keep -> note
            PhotoChange.Remove -> {
                coverStore.delete(note.id)
                if (note.hasHadPhoto()) note.copy(thumb = "", photoVersion = note.photoVersion + 1) else note
            }
            is PhotoChange.Replace -> {
                coverStore.write(note.id, photo.full)
                note.copy(thumb = photo.thumb, photoVersion = note.photoVersion + 1)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("SyncError", "Fotoğraf kaydedilemedi (${note.id}): ${e.message}")
        note // metin yine de kaydedilir
    }

    private fun NoteEntity.hasHadPhoto() = photoVersion > 0 || thumb.isNotEmpty()

    override suspend fun loadCover(noteId: String): ByteArray? {
        val note = localDataSource.getNoteById(noteId) ?: return null
        if (note.thumb.isEmpty()) return null
        coverStore.read(noteId)?.let { return it }
        val remote = (raced { remoteDataSource.getCover(noteId) } as? Raced.Done)?.value ?: return null
        runCatching { coverStore.write(noteId, remote) }
        return remote
    }

    override suspend fun getNoteById(id: String): NoteEntity? {
        return localDataSource.getNoteById(id) // noteDao yerine localDataSource
    }

}