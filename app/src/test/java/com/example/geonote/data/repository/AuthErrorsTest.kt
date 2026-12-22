package com.example.geonote.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class AuthErrorsTest {
    @Test
    fun deleteAccount_wrongPassword() {
        assertEquals("Şifre yanlış.", deleteAccountErrorMessage("ERROR_WRONG_PASSWORD", false))
        assertEquals("Şifre yanlış.", deleteAccountErrorMessage("ERROR_INVALID_CREDENTIAL", true))
    }

    @Test
    fun deleteAccount_network() {
        assertEquals("Bağlantı yok. İnternete bağlanıp tekrar dene.", deleteAccountErrorMessage(null, true))
    }

    @Test
    fun deleteAccount_other() {
        assertEquals("Hesap silinemedi, biraz sonra tekrar dene.", deleteAccountErrorMessage(null, false))
    }
}
