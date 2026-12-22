package com.example.geonote.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class MapType { NORMAL, HYBRID }

interface MapSettingsRepository {
    val mapType: StateFlow<MapType>
    fun setMapType(type: MapType)
}

@Singleton
class MapSettingsRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context
) : MapSettingsRepository {

    private val prefs = context.getSharedPreferences("geonote_settings", Context.MODE_PRIVATE)

    private val _mapType = MutableStateFlow(
        if (prefs.getString(KEY, "normal") == "hybrid") MapType.HYBRID else MapType.NORMAL
    )
    override val mapType: StateFlow<MapType> = _mapType.asStateFlow()

    override fun setMapType(type: MapType) {
        _mapType.value = type
        prefs.edit().putString(KEY, if (type == MapType.HYBRID) "hybrid" else "normal").apply()
    }

    private companion object {
        const val KEY = "map_type"
    }
}
