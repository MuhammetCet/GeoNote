package com.example.geonote.data.model

import com.firebase.geofire.GeoFireUtils
import com.firebase.geofire.GeoLocation
import com.google.firebase.firestore.FieldValue

data class NoteNetwork(val id : String="",
    val title : String="",val description: String=""
, val latitude: Double=0.0,val longitude: Double=0.0
,val timestamp: Long=0L,
    val ownerId: String = "",val ownerName: String = "",
    val visibility: String = "private",//"private" veya "public"
    val geohash: String = "",val helpfulCount: Long = 0,
    val unhelpfulCount: Long = 0,
    val thumb: String = "") {//issyns olmaz firebasenin ihtiyacı yok veri geldiyse gelmiştir,DEFAULT DEĞERLERİ OLMAK ZORUNDA
}
//NoteEntity->NoteNetwork
fun NoteEntity.toNetwork(ownerName: String = "") : NoteNetwork{
return NoteNetwork(
    id = this.id,
    title = this.title,
    description = this.description,
    latitude = this.latitude,
    longitude = this.longitude,
    timestamp = this.timestamp,
    ownerId = this.ownerId,
    ownerName = ownerName,
    visibility = if (this.isPublic) "public" else "private",
    thumb = this.thumb,
    geohash = GeoFireUtils.getGeoHashForLocation(GeoLocation(this.latitude, this.longitude)))

}
//NoteNetwork->NoteEntity
fun NoteNetwork.toEntity(isSynced: Boolean=true) : NoteEntity{
    return NoteEntity(
        id=this.id,
        title=this.title,
        description=this.description,
        latitude=this.latitude,
        longitude=this.longitude,
        timestamp=this.timestamp,
        isSynced=isSynced,
        ownerId=this.ownerId,
        isPublic=this.visibility == "public",
        thumb=this.thumb,
        photoVersion=if (this.thumb.isEmpty()) 0L else 1L
    )
}

//Sahibin yazabileceği alanlar (helpfulCount/unhelpfulCount sadece batch ile değişir)
fun NoteNetwork.toOwnerWriteMap(): Map<String, Any> = mapOf(
    "id" to id,
    "title" to title,
    "description" to description,
    "latitude" to latitude,
    "longitude" to longitude,
    "timestamp" to timestamp,
    "ownerId" to ownerId,
    "ownerName" to ownerName,
    "visibility" to visibility,
    "geohash" to geohash,
    // Yazmalar merge ile yapılır: fotoğraf yoksa alan silinir (belgede hiç görünmez)
    "thumb" to thumb.ifEmpty { FieldValue.delete() }
)
