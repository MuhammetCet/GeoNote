package com.example.geonote.ui.onboarding

import com.example.geonote.testing.FakeAuthRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeOnboardingRepository(override var isSeen: Boolean = false) : OnboardingRepository {
    override fun markSeen() {
        isSeen = true
    }
}

class OnboardingViewModelTest {
    private val repo = FakeOnboardingRepository()
    private val auth = FakeAuthRepository()
    private fun viewModel() = OnboardingViewModel(repo, auth)

    @Test
    fun `cikis yapmis ve tanitimi gormemis kullaniciya gosterilir`() {
        assertTrue(viewModel().shouldShow())
        assertFalse(repo.isSeen)
    }

    @Test
    fun `gorulduyse tekrar gosterilmez`() {
        repo.isSeen = true
        assertFalse(viewModel().shouldShow())
    }

    @Test
    fun `giris yapmis kullaniciya gosterilmez ve goruldu sayilir`() {
        auth.currentUserId = "uid1"
        assertFalse(viewModel().shouldShow())
        assertTrue(repo.isSeen) // sonradan cikis yapsa da cikmaz
    }

    @Test
    fun `finish goruldu olarak isaretler`() {
        viewModel().finish()
        assertTrue(repo.isSeen)
    }

    @Test
    fun `son sayfaya kadar Ileri, son sayfada Basla`() {
        val vm = viewModel()
        assertEquals(3, vm.pageCount)
        assertFalse(vm.isLastPage(0))
        assertFalse(vm.isLastPage(1))
        assertTrue(vm.isLastPage(2))
    }
}
