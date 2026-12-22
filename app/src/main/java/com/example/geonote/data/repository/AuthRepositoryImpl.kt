package com.example.geonote.data.repository

import com.example.geonote.data.model.ProfileDetails
import com.example.geonote.data.model.SocialLinks
import com.example.geonote.data.model.UserProfile
import com.example.geonote.data.moderation.ContentFilter
import com.example.geonote.data.moderation.Verdict
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuthException
import com.example.geonote.data.datasource.remote.FirestoreProvider
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import android.util.Log
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

class AuthRepositoryImpl @Inject constructor(
    private val auth: Lazy<FirebaseAuth>,
    private val fireStore: FirestoreProvider
) : AuthRepository {

    private val users get() = fireStore.get().collection("users")

    // uid -> profil adı önbelleği (çıkışta temizlenir)
    // Tek değişmez çift: iki alanın tutarsız okunmasını önler.
    @Volatile
    private var cachedName: Pair<String, String>? = null

    override val currentUserId: String?
        get() = auth.get().currentUser?.takeIf { !it.isAnonymous }?.uid

    override val isEmailVerified: Boolean
        get() = auth.get().currentUser?.isEmailVerified == true

    // Hataları Türkçe mesaja çevirip Result.failure olarak döndürür.
    private suspend fun <T> runAuth(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: TimeoutCancellationException) {
        // withTimeout zaman aşımı: çağıranın iptali değil, normal hata sayılır
        Result.failure(Exception(authErrorMessage(null)))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception(authErrorMessage((e as? FirebaseAuthException)?.errorCode)))
    }

    override suspend fun register(displayName: String, email: String, password: String): Result<Unit> {
        // 1) Hesap oluşturma (başarılıysa kullanıcı zaten oturum açmış olur)
        val user = try {
            auth.get().createUserWithEmailAndPassword(email, password).await().user
                ?: throw IllegalStateException("Kullanıcı oluşturulamadı")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.failure(Exception(authErrorMessage((e as? FirebaseAuthException)?.errorCode)))
        }
        // 2) Profil yazımı. Başarısız olursa oturum korunur; Görev 4'teki NeedsProfile
        // yolu bir sonraki girişte adı sorup profili tamamlar.
        try {
            writeProfile(user.uid, displayName)
        } catch (e: TimeoutCancellationException) {
            return Result.failure(Exception(PROFILE_FAILED))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.failure(Exception(PROFILE_FAILED))
        }
        // 3) Doğrulama e-postası kritik değil; hata olursa Profil sekmesinde "tekrar gönder" sunulur.
        try {
            user.sendEmailVerification().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AuthRepository", "Doğrulama e-postası gönderilemedi", e)
        }
        return Result.success(Unit)
    }

    override suspend fun login(email: String, password: String): Result<Unit> = runAuth {
        auth.get().signInWithEmailAndPassword(email, password).await()
        Unit
    }

    override suspend fun sendPasswordReset(email: String): Result<Unit> = runAuth {
        auth.get().sendPasswordResetEmail(email).await()
        Unit
    }

    override suspend fun resendVerification(): Result<Unit> = runAuth {
        val user = auth.get().currentUser ?: throw IllegalStateException("Oturum yok")
        user.sendEmailVerification().await()
        Unit
    }

    // Sıra önemli: önce reload, sonra token yenileme (Firestore kuralları token'daki email_verified'a bakar).
    override suspend fun refreshVerification(): Result<Boolean> = runAuth {
        val user = auth.get().currentUser ?: throw IllegalStateException("Oturum yok")
        user.reload().await()
        user.getIdToken(true).await()
        user.isEmailVerified
    }

    /** Belge yoksa null; ağ/izin hatasında exception fırlatır. */
    override suspend fun getProfile(uid: String): UserProfile? {
        val doc = if (uid == currentUserId) {
            // Hızlı açılış: kendi profilim telefonun önbelleğinde varsa sunucuyu beklemeden onu kullan.
            val cached = try {
                users.document(uid).get(Source.CACHE).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null // önbellekte yok
            }
            if (cached != null && cached.exists()) {
                // Beklemeden tazele: başka cihazda yapılan değişiklik sonraki açılışta görünsün
                users.document(uid).get(Source.SERVER)
                cached
            } else users.document(uid).get().await()
        } else {
            // Başkasının profili: önce sunucu (güncel olsun); yalnız sunucu okunamazsa (çevrimdışı) önbellek
            try {
                users.document(uid).get(Source.SERVER).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                users.document(uid).get(Source.CACHE).await().takeIf { it.exists() } ?: throw e
            }
        }
        if (!doc.exists()) return null
        return UserProfile(
            uid = uid,
            displayName = doc.getString("displayName") ?: "",
            createdAt = doc.getLong("createdAt") ?: 0,
            bio = doc.getString("bio") ?: "",
            city = doc.getString("city") ?: "",
            interests = (doc.get("interests") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
            instagram = doc.getString("instagram") ?: "",
            photo = doc.getString("photo") ?: "",
            socialsPublic = doc.getBoolean("socialsPublic") ?: true,
            nameStatus = doc.getString("nameStatus").orEmpty()
        )
    }

    /** Profil yoksa null; ağ/izin hatasında exception fırlatır. */
    override suspend fun myDisplayName(): String? {
        val uid = currentUserId ?: return null
        cachedName?.let { if (it.first == uid) return it.second }
        val name = getProfile(uid)?.displayName ?: return null
        cachedName = uid to name
        return name
    }

    override suspend fun isMyNameApproved(): Boolean {
        val profile = currentUserId?.let { getProfile(it) } ?: return true
        return when (profile.nameStatus) {
            "approved" -> true
            // Süzgeçten önce açılmış hesaplar: ad yine de denetlenir
            "" -> ContentFilter.checkName(profile.displayName) == Verdict.CLEAN
            else -> false
        }
    }

    override suspend fun createProfile(displayName: String): Result<Unit> = runAuth {
        val uid = currentUserId ?: throw IllegalStateException("Oturum yok")
        writeProfile(uid, displayName)
    }

    override suspend fun updateProfile(
        details: ProfileDetails?, links: SocialLinks?, socialsPublic: Boolean?
    ): Result<Unit> {
        val uid = currentUserId ?: return Result.failure(IllegalStateException("Oturum yok"))
        return try {
            val userRef = users.document(uid)
            val batch = fireStore.get().batch()
            val fields = mutableMapOf<String, Any>()
            if (details != null) {
                fields["bio"] = details.bio
                fields["city"] = details.city
                fields["interests"] = details.interests
                fields["instagram"] = details.instagram
            }
            if (socialsPublic != null) fields["socialsPublic"] = socialsPublic
            if (links != null) {
                // Herkese açık profil belgesinde eski Instagram alanı kalmasın
                fields["instagram"] = ""
                batch.set(
                    userRef.collection("social").document("links"),
                    mapOf("instagram" to links.instagram, "x" to links.x,
                        "tiktok" to links.tiktok, "facebook" to links.facebook)
                )
            }
            if (fields.isNotEmpty()) batch.update(userRef, fields)
            // Zaman aşımı çağıranda: iptal olsa da yazma Firestore tarafından kuyruğa alınmıştır
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateProfilePhoto(base64: String): Result<Unit> = runAuth {
        val uid = currentUserId ?: throw IllegalStateException("Oturum yok")
        withTimeout(20_000) { users.document(uid).update("photo", base64).await() }
    }

    /** Gizli/yok: success(null). Ağ gibi başka hata: failure (boş sanılıp üzerine yazılmasın). */
    override suspend fun getSocialLinks(uid: String): Result<SocialLinks?> {
        val doc = try {
            users.document(uid).collection("social").document("links").get().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            return if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                Result.success(null) // gizli
            } else {
                Result.failure(e)
            }
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (!doc.exists()) return Result.success(null)
        return Result.success(SocialLinks(
            instagram = doc.getString("instagram").orEmpty(),
            x = doc.getString("x").orEmpty(),
            tiktok = doc.getString("tiktok").orEmpty(),
            facebook = doc.getString("facebook").orEmpty()
        ))
    }

    private suspend fun writeProfile(uid: String, displayName: String) {
        val data = mutableMapOf<String, Any>("displayName" to displayName, "createdAt" to System.currentTimeMillis())
        // Şüpheli ad: hesap açılır ama yönetici onaylayana dek paylaşımları da onaya düşer
        if (ContentFilter.checkName(displayName) != Verdict.CLEAN) data["nameStatus"] = "pending"
        // Çevrimdışıyken set().await() hiç dönmez; zaman aşımı hata sayılır.
        withTimeout(15_000) { users.document(uid).set(data).await() }
        cachedName = uid to displayName
    }

    override suspend fun deleteAccount(password: String): Result<Unit> {
        val user = auth.get().currentUser
        val email = user?.email
        val uid = currentUserId
        if (user == null || email == null || uid == null) {
            return Result.failure(Exception(deleteAccountErrorMessage(null, false)))
        }
        return try {
            // 1) Yeniden doğrulama (yanlış şifre burada yakalanır; henüz hiçbir şey silinmedi)
            withTimeout(DELETE_STEP_TIMEOUT_MS) {
                user.reauthenticate(EmailAuthProvider.getCredential(email, password)).await()
            }
            // 2) Anılar: sunucudan okunur (önbellekten okunan liste eksik olabilir); 450'lik gruplar
            val db = fireStore.get()
            val notesRef = db.collection("notes")
            repeat(MAX_NOTE_ROUNDS) {
                val snap = withTimeout(DELETE_STEP_TIMEOUT_MS) {
                    notesRef.whereEqualTo("ownerId", uid).get(Source.SERVER).await()
                }
                if (snap.isEmpty) return@repeat
                // Fotoğraflı anı iki yazma sayılır (not + media/cover)
                snap.documents.chunked(BATCH_LIMIT / 2).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach {
                        batch.delete(it.reference)
                        if (it.contains("thumb")) batch.delete(it.reference.collection("media").document("cover"))
                    }
                    withTimeout(DELETE_STEP_TIMEOUT_MS) { batch.commit().await() }
                }
            }
            // 3) Engel listesi, sosyal bağlantılar ve profil
            val userRef = users.document(uid)
            val blocked = withTimeout(DELETE_STEP_TIMEOUT_MS) {
                userRef.collection("blocked").get(Source.SERVER).await()
            }
            blocked.documents.chunked(BATCH_LIMIT / 2).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach {
                    batch.delete(it.reference)
                    batch.delete(users.document(it.id).collection("blockedBy").document(uid))
                }
                withTimeout(DELETE_STEP_TIMEOUT_MS) { batch.commit().await() }
            }
            val profileBatch = db.batch()
            profileBatch.delete(userRef.collection("social").document("links"))
            profileBatch.delete(userRef)
            withTimeout(DELETE_STEP_TIMEOUT_MS) { profileBatch.commit().await() }
            // 4) Firebase hesabı (başarılıysa oturum da kapanır)
            withTimeout(DELETE_STEP_TIMEOUT_MS) { user.delete().await() }
            cachedName = null
            Result.success(Unit)
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Result.failure(Exception(deleteAccountErrorMessage(null, true)))
            } else throw e
        } catch (e: Exception) {
            Log.w("AuthRepository", "Hesap silinemedi", e)
            val network = e is FirebaseNetworkException ||
                (e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.UNAVAILABLE
            Result.failure(Exception(deleteAccountErrorMessage((e as? FirebaseAuthException)?.errorCode, network)))
        }
    }

    override fun signOut() {
        auth.get().signOut()
        cachedName = null
    }

    private companion object {
        const val DELETE_STEP_TIMEOUT_MS = 20_000L
        const val BATCH_LIMIT = 450
        const val MAX_NOTE_ROUNDS = 5
        const val PROFILE_FAILED =
            "Hesabın oluşturuldu ama profilin kaydedilemedi. Tekrar giriş yaptığında adını soracağız."
    }
}
