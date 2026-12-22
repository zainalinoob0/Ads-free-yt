package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val StreamForgeDarkScheme = darkColorScheme(
    primary = ForgeAmber,
    onPrimary = Color(0xFF1E0D02),
    primaryContainer = ForgeAmberContainer,
    onPrimaryContainer = ForgeAmberLight,
    secondary = SignalCyan,
    onSecondary = Color(0xFF041D24),
    secondaryContainer = SignalCyanContainer,
    onSecondaryContainer = Color(0xFF9CEBFA),
    tertiary = ShieldEmerald,
    onTertiary = Color(0xFF032016),
    tertiaryContainer = ShieldEmeraldContainer,
    onTertiaryContainer = Color(0xFF6EE7B7),
    error = TubeCrimson,
    onError = Color.White,
    errorContainer = TubeCrimsonContainer,
    onErrorContainer = Color(0xFFFDA4AF),
    background = ObsidianBg,
    onBackground = ObsidianText,
    surface = ObsidianSurface,
    onSurface = ObsidianText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianTextMuted,
    surfaceContainerLowest = Color(0xFF07090D),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2B3548),
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1E2636),
)

private val StreamForgeLightScheme = lightColorScheme(
    primary = ForgeAmberDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5D3),
    onPrimaryContainer = Color(0xFF4A1900),
    secondary = SignalCyanMuted,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF083344),
    tertiary = Color(0xFF047857),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    error = Color(0xFFBE123C),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337),
    background = LightBg,
    onBackground = LightText,
    surface = LightSurface,
    onSurface = LightText,
    surfaceVariant = LightSurfaceHigh,
    onSurfaceVariant = LightTextMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FAFD),
    surfaceContainer = LightSurfaceHigh,
    surfaceContainerHigh = LightSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD6DDE8),
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0),
)

val StreamForgeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun StreamForgeTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) StreamForgeDarkScheme else StreamForgeLightScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = StreamForgeShapes,
        content = content,
    )
}
