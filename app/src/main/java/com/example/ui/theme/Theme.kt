package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MinhaTvDarkColorScheme =
    darkColorScheme(
        primary = ElectricCyan,
        onPrimary = ObsidianBg,
        primaryContainer = CyanMuted,
        onPrimaryContainer = TextPrimary,
        secondary = TealAccent,
        onSecondary = ObsidianBg,
        secondaryContainer = CardElevated,
        onSecondaryContainer = TextPrimary,
        tertiary = StatusOnline,
        onTertiary = ObsidianBg,
        background = ObsidianBg,
        onBackground = TextPrimary,
        surface = SlateSurface,
        onSurface = TextPrimary,
        surfaceVariant = SlateSurfaceVariant,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = ObsidianBg,
        surfaceContainerLow = SlateSurface,
        surfaceContainer = SlateSurfaceVariant,
        surfaceContainerHigh = CardElevated,
        outline = BorderSubtle,
        outlineVariant = BorderSubtle,
        error = StatusOffline,
        onError = TextPrimary,
    )

private val MinhaTvShapes =
    Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(18.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )

@Composable
fun MinhaTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MinhaTvDarkColorScheme,
        typography = Typography,
        shapes = MinhaTvShapes,
        content = content,
    )
}
