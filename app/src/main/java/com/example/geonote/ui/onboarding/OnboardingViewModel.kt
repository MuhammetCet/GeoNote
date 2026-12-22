package com.example.geonote.ui.onboarding

import androidx.lifecycle.ViewModel
import com.example.geonote.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val repository: OnboardingRepository,
    private val auth: AuthRepository
) : ViewModel() {

    val pageCount = 3

    fun isLastPage(position: Int): Boolean = position >= pageCount - 1

    // Yalnız çıkış yapmış ve henüz görmemiş kullanıcıya. Giriş yapmış kullanıcı görmüş sayılır:
    // sonradan çıkış yapsa da tanıtım karşısına çıkmaz.
    fun shouldShow(): Boolean {
        if (repository.isSeen) return false
        if (auth.currentUserId != null) {
            repository.markSeen()
            return false
        }
        return true
    }

    fun finish() = repository.markSeen()
}
