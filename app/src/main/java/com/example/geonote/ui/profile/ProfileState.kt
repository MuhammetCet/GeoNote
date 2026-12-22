package com.example.geonote.ui.profile

import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.model.SocialLinks
import com.example.geonote.data.model.UserProfile

sealed class ProfileState {
    object Loading : ProfileState()
    data class Loaded(
        val profile: UserProfile,
        val isMe: Boolean,
        val isVerified: Boolean,
        val publicNotes: List<PublicNote> = emptyList(),
        val stats: ProfileStats = ProfileStats(),
        // Okunabilen sosyal bağlantılar (başkasında gizliyse null)
        val socials: SocialLinks? = null,
        val socialsPublic: Boolean = true,
        // false: sosyal bağlantılar okunamadı (ağ hatası); kaydederken üzerine yazılmamalı
        val socialsLoaded: Boolean = true,
        // Bu kullanıcıyı ben engelledim: anıları gizlenir
        val isBlocked: Boolean = false
    ) : ProfileState()
    data class Error(val message: String, val isMe: Boolean = false) : ProfileState()
}

// Profil başlığındaki sayılar. notes: toplam anı (yalnız kendi profilimde bilinir, başkasında null)
data class ProfileStats(
    val notes: Int? = null,
    val publicNotes: Int = 0,
    val helpfulReceived: Long = 0
)
