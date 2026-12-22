package com.example.geonote.testing

import com.example.geonote.data.repository.MapSettingsRepository
import com.example.geonote.data.repository.MapType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeMapSettingsRepository : MapSettingsRepository {
    private val state = MutableStateFlow(MapType.NORMAL)
    override val mapType: StateFlow<MapType> = state
    val saved = mutableListOf<MapType>()
    override fun setMapType(type: MapType) {
        saved += type
        state.value = type
    }
}
