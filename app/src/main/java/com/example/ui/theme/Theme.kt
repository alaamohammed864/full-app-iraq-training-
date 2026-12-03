package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = TealPrimary,
    onPrimary = Color.White,
    primaryContainer = TealSoft,
    onPrimaryContainer = TealDeep,
    secondary = TealHeader,
    onSecondary = Color.White,
    secondaryContainer = CardMuted,
    onSecondaryContainer = TextPrimary,
    tertiary = GoldMedal,
    onTertiary = TextPrimary,
    background = SurfacePage,
    onBackground = TextPrimary,
    surface = CardWhite,
    onSurface = TextPrimary,
    surfaceVariant = CardMuted,
    onSurfaceVariant = TextSecondary,
    outline = TealBorder,
    outlineVariant = DividerSoft,
    error = ErrorCoral,
    onError = Color.White,
    errorContainer = ErrorSurface,
    onErrorContainer = ErrorCoral,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF3CB5BE),
    onPrimary = Color(0xFF042629),
    primaryContainer = TealDark,
    onPrimaryContainer = TealSoft,
    secondary = TealHeader,
    onSecondary = Color.White,
    secondaryContainer = DarkCardElevated,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = GoldMedal,
    onTertiary = TextPrimary,
    background = DarkSurfacePage,
    onBackground = DarkTextPrimary,
    surface = DarkCard,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkCardElevated,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF3E0606),
    errorContainer = Color(0xFF4C1717),
    onErrorContainer = Color(0xFFFFDADA),
)

val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun IraqiEducationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
