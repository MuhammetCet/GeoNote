package com.example.geonote.data.datasource.remote

import com.example.geonote.data.model.NoteEntity
import com.example.geonote.data.model.NoteNetwork

interface RemoteDataSource  {

    //firebase veri ekleme
    // Not ve (değiştiyse) tam kapak fotoğrafı aynı batch'te yazılır
    suspend fun addNoteToFireBase(note: NoteNetwork, cover: CoverChange)

    // notes/{id}/media/cover; belge yoksa ya da okunamıyorsa null
    suspend fun getCover(noteId: String): ByteArray?

    //firebase veri silme
    suspend fun deleteFromFireBase(note: String, hadPhoto: Boolean)

    //sadece benim notlarım
    suspend fun getMyNotes(ownerId: String): MyNotes

    // Çıkışta: Firestore'un diskteki önbelleğini siler (asla fırlatmaz)
    suspend fun clearLocalCache()

}

// fromServer = false: çevrimdışı önbellek; liste eksik olabilir, "silinmiş" sonucu çıkarılamaz
data class MyNotes(val notes: List<NoteNetwork>, val fromServer: Boolean)

// Yükleme sırasında tam fotoğraf belgesine ne yapılacağı
sealed class CoverChange {
    object Keep : CoverChange()
    object Delete : CoverChange()
    class Put(val jpeg: ByteArray) : CoverChange()
}
