package com.example.geonote.data.model

// users/{uid} belgesi. uid belge kimliğidir, alan olarak yazılmaz.
// displayName ve createdAt kayıtta yazılır ve değişmez; diğerleri kullanıcı tarafından düzenlenir.
data class UserProfile(
    val uid: String = "",
    val displayName: String = "",
    val createdAt: Long = 0,
    val bio: String = "",
    val city: String = "",
    val interests: List<String> = emptyList(),
    val instagram: String = "",
    // Profil fotoğrafı: 256x256 JPEG, Base64 metin (boşsa baş harf gösterilir)
    val photo: String = "",
    // Sosyal medya hesapları herkese açık mı (belgede yoksa açık sayılır)
    val socialsPublic: Boolean = true,
    // Kullanıcı adı incelemesi: "" ya da "approved" = sorun yok, "pending", "rejected"
    val nameStatus: String = ""
)
