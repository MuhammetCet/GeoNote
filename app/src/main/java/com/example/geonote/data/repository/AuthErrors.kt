package com.example.geonote.data.repository

// FirebaseAuthException.errorCode değerini kullanıcıya gösterilecek Türkçe mesaja çevirir.
fun authErrorMessage(errorCode: String?): String = when (errorCode) {
    "ERROR_INVALID_EMAIL" -> "Geçerli bir e-posta adresi girin."
    "ERROR_EMAIL_ALREADY_IN_USE" -> "Bu e-posta ile zaten bir hesap var."
    "ERROR_WEAK_PASSWORD" -> "Şifre en az 6 karakter olmalı."
    "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" ->
        "E-posta veya şifre hatalı."
    "ERROR_TOO_MANY_REQUESTS" -> "Çok fazla deneme yapıldı, biraz sonra tekrar deneyin."
    else -> "Bir hata oluştu, internet bağlantınızı kontrol edin."
}

// Hesap silme hatası: yanlış şifre / bağlantı yok / diğerleri ayrı mesaj alır
fun deleteAccountErrorMessage(errorCode: String?, network: Boolean): String = when {
    errorCode == "ERROR_WRONG_PASSWORD" || errorCode == "ERROR_INVALID_CREDENTIAL" -> "Şifre yanlış."
    errorCode == "ERROR_TOO_MANY_REQUESTS" -> "Çok fazla deneme yapıldı, biraz sonra tekrar dene."
    errorCode == "ERROR_REQUIRES_RECENT_LOGIN" -> "Güvenlik için çıkış yapıp tekrar giriş yap, sonra yeniden dene."
    network -> "Bağlantı yok. İnternete bağlanıp tekrar dene."
    else -> "Hesap silinemedi, biraz sonra tekrar dene."
}
