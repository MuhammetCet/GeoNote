package com.example.geonote.ui.moderation

import com.example.geonote.data.repository.ModerationItem
import com.example.geonote.testing.FakeModerationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModerationViewModelTest {
    private val a = ModerationItem.PendingName("a", "Ali")
    private val b = ModerationItem.ReportedUser("b", "Banu", listOf("Spam"), listOf("r1"))
    private val repo = FakeModerationRepository().apply { items = Result.success(listOf(a, b)) }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun ModerationViewModel.keys() = (state.value as ModerationState.Loaded).items.map { it.key }

    @Test
    fun decision_removesOnlyThatItem() {
        val vm = ModerationViewModel(repo)
        vm.approve(a)
        assertEquals(listOf("ruser:b"), vm.keys())
        vm.reject(b)
        assertTrue(vm.keys().isEmpty())
        assertEquals(listOf("name:a") to listOf("ruser:b"), repo.approved to repo.rejected)
    }

    @Test
    fun failedDecision_keepsItem() {
        repo.decision = Result.failure(IllegalStateException())
        val vm = ModerationViewModel(repo)
        vm.reject(a)
        assertEquals(2, vm.keys().size)
    }

    @Test
    fun loadError_thenRetry() {
        repo.items = Result.failure(IllegalStateException())
        val vm = ModerationViewModel(repo)
        assertTrue(vm.state.value is ModerationState.Error)
        repo.items = Result.success(emptyList())
        vm.load()
        assertTrue(vm.keys().isEmpty())
    }
}
