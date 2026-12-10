package com.flowread.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = TealContainer,
    onPrimaryContainer = TealDark,
    secondary = Color(0xFF4A6365),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFE7E6),
    onSecondaryContainer = Color(0xFF0B3436),
    tertiary = Amber,
    onTertiary = Color.White,
    tertiaryContainer = AmberLight,
    onTertiaryContainer = Color(0xFF2B1B00),
    background = Sand,
    onBackground = Ink,
    surface = SurfaceWhite,
    onSurface = Ink,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = MutedInk,
    outline = Color(0xFF708786),
    outlineVariant = SoftLine,
    error = MissRed,
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = TealLight,
    onPrimary = Color(0xFF003739),
    primaryContainer = Color(0xFF005053),
    onPrimaryContainer = Color(0xFFB7ECEE),
    secondary = Color(0xFFB3CCCB),
    onSecondary = Color(0xFF1D3536),
    secondaryContainer = Color(0xFF334C4D),
    onSecondaryContainer = Color(0xFFCFE7E6),
    tertiary = Color(0xFFF2C36B),
    onTertiary = Color(0xFF472A00),
    tertiaryContainer = Color(0xFF654000),
    onTertiaryContainer = Color(0xFFFFDEA1),
    background = Color(0xFF0E1514),
    onBackground = Color(0xFFDCE5E3),
    surface = Color(0xFF141D1C),
    onSurface = Color(0xFFDCE5E3),
    surfaceVariant = Color(0xFF263331),
    onSurfaceVariant = Color(0xFFB8C9C7),
    outline = Color(0xFF829795),
    outlineVariant = Color(0xFF3B4A49),
    error = MissRedDark,
    onError = Color(0xFF690005),
)

@Composable
fun FlowReadTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = FlowReadTypography,
        content = content,
    )
}
