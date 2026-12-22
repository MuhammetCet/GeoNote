package com.example.geonote.ui.moderation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.geonote.data.repository.ModerationItem
import com.example.geonote.data.repository.ModerationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class ModerationState {
    object Loading : ModerationState()
    data class Loaded(val items: List<ModerationItem>) : ModerationState()
    object Error : ModerationState()
}

@HiltViewModel
class ModerationViewModel @Inject constructor(private val repository: ModerationRepository) : ViewModel() {

    private val _state = MutableStateFlow<ModerationState>(ModerationState.Loading)
    val state: StateFlow<ModerationState> = _state.asStateFlow()

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val message: SharedFlow<String> = _message.asSharedFlow()

    private val inFlight = mutableSetOf<String>()

    init { load() }

    fun load() {
        _state.value = ModerationState.Loading
        viewModelScope.launch {
            _state.value = repository.queue().fold({ ModerationState.Loaded(it) }, { ModerationState.Error })
        }
    }

    fun approve(item: ModerationItem) = decide(item) { repository.approve(item) }
    fun reject(item: ModerationItem) = decide(item) { repository.reject(item) }

    // Karar sunucuya yazılınca kart listeden kalkar; hata olursa kalır
    private fun decide(item: ModerationItem, action: suspend () -> Result<Unit>) {
        if (!inFlight.add(item.key)) return
        viewModelScope.launch {
            try {
                action().onSuccess {
                    val current = _state.value as? ModerationState.Loaded ?: return@onSuccess
                    _state.value = ModerationState.Loaded(current.items.filter { it.key != item.key })
                }.onFailure { _message.tryEmit("İşlem yapılamadı. Bağlantını kontrol edip tekrar dene.") }
            } finally {
                inFlight.remove(item.key)
            }
        }
    }
}
