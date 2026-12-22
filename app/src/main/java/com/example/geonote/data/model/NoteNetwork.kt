package com.example.geonote.data.model

import com.example.geonote.data.moderation.ContentFilter
import com.example.geonote.data.moderation.ReviewState
import com.example.geonote.data.moderation.Verdict
import com.example.geonote.data.moderation.Visibility
import com.firebase.geofire.GeoFireUtils
import com.firebase.geofire.GeoLocation
import com.google.firebase.firestore.FieldValue

data class NoteNetwork(val id : String="",
    val title : String="",val description: String=""
, val latitude: Double=0.0,val longitude: Double=0.0
,val timestamp: Long=0L,
    val ownerId: String = "",val ownerName: String = "",
    val visibility: String = "private",//Visibility: private | public | pending | rejected
    val geohash: String = "",val helpfulCount: Long = 0,
    val unhelpfulCount: Long = 0,
    val thumb: String = "") {//issyns olmaz firebasenin ihtiyacı yok veri geldiyse gelmiştir,DEFAULT DEĞERLERİ OLMAK ZORUNDA
}
// Paylaşılmak istenen anı gerçekten yayınlansın mı? nameApproved = false: kullanıcı adı onay bekliyor
fun NoteEntity.targetVisibility(nameApproved: Boolean = true): String {
    val verdict = ContentFilter.check(title, description)
    return when {
        !isPublic -> if (review == ReviewState.REJECTED) Visibility.REJECTED else Visibility.PRIVATE
        verdict == Verdict.BANNED -> Visibility.REJECTED
        review == ReviewState.REJECTED || !nameApproved -> Visibility.PENDING
        verdict == Verdict.SUSPICIOUS && review != ReviewState.APPROVED -> Visibility.PENDING
        else -> Visibility.PUBLIC
    }
}

// Buluttaki durumun telefondaki karşılığı
fun reviewOf(visibility: String, title: String, description: String): String = when (visibility) {
    Visibility.PENDING -> ReviewState.PENDING
    Visibility.REJECTED -> ReviewState.REJECTED
    Visibility.PUBLIC ->
        if (ContentFilter.check(title, description) == Verdict.CLEAN) ReviewState.NONE else ReviewState.APPROVED
    else -> ReviewState.NONE
}

//NoteEntity->NoteNetwork
fun NoteEntity.toNetwork(ownerName: String = "", nameApproved: Boolean = true) : NoteNetwork{
return NoteNetwork(
    id = this.id,
    title = this.title,
    description = this.description,
    latitude = this.latitude,
    longitude = this.longitude,
    timestamp = this.timestamp,
    ownerId = this.ownerId,
    ownerName = ownerName,
    visibility = targetVisibility(nameApproved),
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
        isPublic=this.visibility == Visibility.PUBLIC || this.visibility == Visibility.PENDING,
        review=reviewOf(this.visibility, this.title, this.description),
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
