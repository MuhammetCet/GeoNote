package com.example.geonote.ui.common

import android.content.Context
import android.content.res.Configuration
import com.example.geonote.R
import com.google.android.gms.maps.model.MapStyleOptions

val Context.isNightMode: Boolean
    get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES

// Normal harita türünün stili: sistem karanlıktaysa gece stili. Uydu/karma türde stil uygulanmaz.
fun Context.normalMapStyle(): MapStyleOptions = MapStyleOptions.loadRawResourceStyle(
    this, if (isNightMode) R.raw.map_style_night else R.raw.map_style
)
