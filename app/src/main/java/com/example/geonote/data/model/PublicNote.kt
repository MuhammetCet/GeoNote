package com.example.geonote.data.model

// Keşfet'te başkalarına gösterilen not. Bilerek e-posta alanı yoktur.
data class PublicNote(
    val id: String,
    val title: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val timestamp: Long,
    val ownerId: String,
    val ownerName: String,
    val helpfulCount: Long,
    val unhelpfulCount: Long = 0,
    val thumb: String = "",
    val isPublic: Boolean = true
)

fun NoteNetwork.toPublicNote() = PublicNote(
    id = id, title = title, description = description,
    latitude = latitude, longitude = longitude, timestamp = timestamp,
    ownerId = ownerId, ownerName = ownerName, helpfulCount = helpfulCount, unhelpfulCount = unhelpfulCount,
    thumb = thumb, isPublic = visibility == "public"
)
