package com.beatsync.app.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

data class BeatSyncColors(
    val bgMain: Color,
    val bgBar: Color,
    val bgCard: Color,
    val bgCardAlt: Color,
    val borderSubtle: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val isLight: Boolean = false,
)

val DarkPalette = BeatSyncColors(
    bgMain = Color(0xFF121212),
    bgBar = Color(0xFF0A0A0C),
    bgCard = Color(0xFF181818),
    bgCardAlt = Color(0xFF222226),
    borderSubtle = Color(0xFF2C2C32),
    textPrimary = Color(0xFFF5F5F7),
    textMuted = Color(0xFFA7A7A7),
    heroStart = Color(0xFF123322),
    heroEnd = Color(0xFF16161A),
    isLight = false,
)

val AmoledPalette = BeatSyncColors(
    bgMain = Color(0xFF000000),
    bgBar = Color(0xFF000000),
    bgCard = Color(0xFF0B0B0D),
    bgCardAlt = Color(0xFF141418),
    borderSubtle = Color(0xFF222228),
    textPrimary = Color(0xFFFFFFFF),
    textMuted = Color(0xFF9C9CA4),
    heroStart = Color(0xFF0C2618),
    heroEnd = Color(0xFF050507),
    isLight = false,
)

val LightPalette = BeatSyncColors(
    bgMain = Color(0xFFF3F5F8),
    bgBar = Color(0xFFFFFFFF),
    bgCard = Color(0xFFFFFFFF),
    bgCardAlt = Color(0xFFECEFF4),
    borderSubtle = Color(0xFFD6DCE5),
    textPrimary = Color(0xFF111827),
    textMuted = Color(0xFF6B7280),
    heroStart = Color(0xFFD8F5E3),
    heroEnd = Color(0xFFFFFFFF),
    isLight = true,
)

object BeatSyncThemeState {
    var current by mutableStateOf(DarkPalette)
        private set

    fun applyMode(mode: String) {
        current = when (mode) {
            "AMOLED" -> AmoledPalette
            "Claro" -> LightPalette
            else -> DarkPalette
        }
    }
}

val SpotifyGreen = Color(0xFF1DB954)
val SpotifyGreenHover = Color(0xFF1ED760)
val BgMain: Color get() = BeatSyncThemeState.current.bgMain
val BgBar: Color get() = BeatSyncThemeState.current.bgBar
val BgCard: Color get() = BeatSyncThemeState.current.bgCard
val BgCardAlt: Color get() = BeatSyncThemeState.current.bgCardAlt
val BorderSubtle: Color get() = BeatSyncThemeState.current.borderSubtle
val TextPrimary: Color get() = BeatSyncThemeState.current.textPrimary
val TextMuted: Color get() = BeatSyncThemeState.current.textMuted
val HeroStart: Color get() = BeatSyncThemeState.current.heroStart
val HeroEnd: Color get() = BeatSyncThemeState.current.heroEnd
val ErrorRed = Color(0xFFE74C3C)
val WarnGold = Color(0xFFF59E0B)
