package com.example.geonote.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

// Tam kapak fotoğrafları dosyada durur (Room'daki CursorWindow sınırı yüzünden veritabanında değil)
interface CoverStore {
    suspend fun read(noteId: String): ByteArray?
    suspend fun write(noteId: String, bytes: ByteArray)
    suspend fun delete(noteId: String)
    // Çıkış/hesap silme: bütün fotoğraflar ve bekleyen paylaşım kartları
    suspend fun clear()
}

class FileCoverStore @Inject constructor(
    @ApplicationContext private val context: Context
) : CoverStore {

    private val dir get() = File(context.filesDir, "covers")
    private fun file(noteId: String) = File(dir, "${noteId.replace('/', '_')}.jpg")

    override suspend fun read(noteId: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { file(noteId).takeIf { it.isFile }?.readBytes() }.getOrNull()
    }

    // Önce geçici dosya, sonra yeniden adlandırma: yarım dosya kalmaz
    override suspend fun write(noteId: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val temp = File.createTempFile("cover", ".tmp", dir)
        try {
            temp.writeBytes(bytes)
            if (!temp.renameTo(file(noteId))) throw java.io.IOException("Fotoğraf kaydedilemedi")
        } finally {
            temp.delete()
        }
    }

    override suspend fun delete(noteId: String): Unit = withContext(Dispatchers.IO) {
        file(noteId).delete()
    }

    override suspend fun clear(): Unit = withContext(Dispatchers.IO) {
        dir.deleteRecursively()
        File(context.cacheDir, "share").deleteRecursively()
    }
}
