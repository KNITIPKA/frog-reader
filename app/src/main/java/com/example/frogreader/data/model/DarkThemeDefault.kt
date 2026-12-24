package com.example.frogreader.data.model

import com.example.frogreader.data.AppTheme
import kotlinx.serialization.Serializable

@Serializable
enum class DarkThemeDefault(val theme: AppTheme) {
    DUSK(AppTheme.DUSK),
    MIDNIGHT(AppTheme.OLED),
}
