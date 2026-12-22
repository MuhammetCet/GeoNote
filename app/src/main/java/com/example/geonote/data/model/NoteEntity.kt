package com.example.geonote.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.firebase.Timestamp
import java.util.UUID

//Room classı
@Entity(tableName = "notes_table")
data class NoteEntity(@PrimaryKey val id : String= UUID.randomUUID().toString()//id
,   val title: String,val description: String,//başlık açıklama
    val latitude: Double,val longitude: Double,//enlem boylam
    val timestamp: Long= System.currentTimeMillis(),//oluşturulma zamanı
    val isSynced: Boolean=false,//sync doğrulama
    val ownerId: String = "",//notun sahibi (kullanıcı uid)
    val isPublic: Boolean = false,//herkese açık mı
    val thumb: String = "",//kapak fotoğrafının küçük hâli (Base64 JPEG), "" = fotoğraf yok
    val photoVersion: Long = 0,//0 = hiç fotoğraf olmadı; her değişiklikte artar
    val review: String = ""//ReviewState: "" | pending | rejected | approved
){

}
