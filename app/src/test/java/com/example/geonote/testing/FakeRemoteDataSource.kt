package com.example.geonote.testing

import com.example.geonote.data.datasource.remote.CoverChange
import com.example.geonote.data.datasource.remote.RemoteDataSource
import com.example.geonote.data.datasource.remote.MyNotes
import com.example.geonote.data.model.NoteNetwork

class FakeRemoteDataSource : RemoteDataSource {
    val uploaded = mutableListOf<NoteNetwork>()
    val deletedIds = mutableListOf<String>()
    val getMyNotesCalls = mutableListOf<String>()
    var myNotes: List<NoteNetwork> = emptyList()
    var fromServer = false
    var onGetMyNotes: (suspend () -> Unit)? = null

    var failingIds = emptySet<String>()
    // Yükleme sırasında araya girmek için (ör. kullanıcı notu düzenler/siler)
    var beforeAdd: (suspend (NoteNetwork) -> Unit)? = null

    val coverChanges = mutableListOf<CoverChange>()
    val deletedWithPhoto = mutableListOf<Pair<String, Boolean>>()
    val covers = mutableMapOf<String, ByteArray>()

    override suspend fun getCover(noteId: String): ByteArray? = covers[noteId]

    override suspend fun addNoteToFireBase(note: NoteNetwork, cover: CoverChange) {
        beforeAdd?.invoke(note)
        if (note.id in failingIds) throw IllegalStateException("reddedildi")
        coverChanges.add(cover)
        uploaded.add(note)
    }
    override suspend fun deleteFromFireBase(note: String, hadPhoto: Boolean) {
        deletedIds.add(note)
        deletedWithPhoto.add(note to hadPhoto)
    }

    var clearCacheCalls = 0
    // Çıkıştaki sıra denetimi için (ör. oturum kapatıldı mı)
    var onClearCache: (() -> Unit)? = null
    override suspend fun clearLocalCache() {
        onClearCache?.invoke()
        clearCacheCalls++
    }

    override suspend fun getMyNotes(ownerId: String): MyNotes {
        getMyNotesCalls.add(ownerId)
        val result = MyNotes(myNotes, fromServer)
        onGetMyNotes?.invoke()
        return result
    }
}
