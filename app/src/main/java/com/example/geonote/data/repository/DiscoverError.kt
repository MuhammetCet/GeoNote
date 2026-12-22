package com.example.geonote.data.repository

// Keşfet hatalarının türü: ViewModel buna göre Türkçe mesaj seçer
sealed class DiscoverError(message: String) : Exception(message) {
    // Sonuç yalnız önbellekten geldi (internet yok)
    object Offline : DiscoverError("Sonuçlar önbellekten geldi, internet yok.")

    // Firestore dizini (index) henüz hazır değil
    object NotReady : DiscoverError("Firestore dizini hazır değil.")

    // Yazma 10 sn içinde sunucudan onaylanmadı (çevrimdışı): Firestore işlemi kuyruğa aldı,
    // bağlanınca gönderecek. Hata değil; arayüz iyimser durumunu korur.
    object Queued : DiscoverError("Bağlantı yok; bağlanınca gönderilecek.")

    // Aynı kullanıcı aynı anıyı zaten bildirmiş (kurallar ikinci yazmayı reddeder)
    object AlreadyReported : DiscoverError("Bu anıyı zaten bildirdin.")
}
