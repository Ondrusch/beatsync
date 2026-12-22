package com.beatsync.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun BeatSyncTheme(
    themeMode: String = "Escuro",
    content: @Composable () -> Unit,
) {
    BeatSyncThemeState.applyMode(themeMode)
    val p = BeatSyncThemeState.current

    val scheme = if (p.isLight) {
        lightColorScheme(
            primary = SpotifyGreen,
            onPrimary = Color.White,
            secondary = SpotifyGreenHover,
            onSecondary = Color.Black,
            background = p.bgMain,
            onBackground = p.textPrimary,
            surface = p.bgCard,
            onSurface = p.textPrimary,
            surfaceVariant = p.bgCardAlt,
            onSurfaceVariant = p.textMuted,
            outline = p.borderSubtle,
            error = ErrorRed,
        )
    } else {
        darkColorScheme(
            primary = SpotifyGreen,
            onPrimary = Color.White,
            secondary = SpotifyGreenHover,
            onSecondary = Color.Black,
            background = p.bgMain,
            onBackground = p.textPrimary,
            surface = p.bgCard,
            onSurface = p.textPrimary,
            surfaceVariant = p.bgCardAlt,
            onSurfaceVariant = p.textMuted,
            outline = p.borderSubtle,
            error = ErrorRed,
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        content = content,
    )
}
