package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val MancingColorScheme = darkColorScheme(
    primary = OceanCyan,
    onPrimary = OceanDeep,
    primaryContainer = OceanCyanDark,
    onPrimaryContainer = InkLight,
    secondary = AmberGold,
    onSecondary = OceanDeep,
    secondaryContainer = OceanSurfaceVariant,
    onSecondaryContainer = AmberGoldLight,
    tertiary = EmeraldCatch,
    onTertiary = OceanDeep,
    background = OceanDeep,
    onBackground = InkLight,
    surface = OceanSurface,
    onSurface = InkLight,
    surfaceVariant = OceanSurfaceVariant,
    onSurfaceVariant = InkMuted,
    error = CoralAlert,
    onError = InkLight,
    outline = HudBorder
)

@Composable
fun Mancing3DTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MancingColorScheme,
        typography = AppTypography,
        content = content
    )
}
