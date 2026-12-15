package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Fernan2sLightColorScheme = lightColorScheme(
    primary = TailoredNavy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4F5),
    onPrimaryContainer = TailoredNavyDeep,
    secondary = EmbroideryAmber,
    onSecondary = Color.White,
    secondaryContainer = EmbroideryAmberContainer,
    onSecondaryContainer = OnEmbroideryAmberContainer,
    tertiary = FiscalEmerald,
    onTertiary = Color.White,
    tertiaryContainer = FiscalEmeraldContainer,
    onTertiaryContainer = OnFiscalEmeraldContainer,
    error = AlertCrimson,
    onError = Color.White,
    errorContainer = AlertCrimsonContainer,
    onErrorContainer = OnAlertCrimsonContainer,
    background = WarmChalkCanvas,
    onBackground = InkPrimary,
    surface = PureSurface,
    onSurface = InkPrimary,
    surfaceVariant = SoftSlateSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = SlateOutline
)

private val Fernan2sDarkColorScheme = darkColorScheme(
    primary = Color(0xFF7CB4EE),
    onPrimary = TailoredNavyDeep,
    primaryContainer = TailoredNavyLight,
    onPrimaryContainer = IceInk,
    secondary = EmbroideryGold,
    onSecondary = Color(0xFF2E1500),
    secondaryContainer = Color(0xFF5C3404),
    onSecondaryContainer = EmbroideryAmberContainer,
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = FiscalEmeraldContainer,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = AlertCrimsonContainer,
    background = ObsidianCanvas,
    onBackground = IceInk,
    surface = ObsidianSurface,
    onSurface = IceInk,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = MutedIceInk,
    outline = ObsidianOutline
)

private val Fernan2sShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun Fernan2sTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) Fernan2sDarkColorScheme else Fernan2sLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Fernan2sTypography,
        shapes = Fernan2sShapes,
        content = content
    )
}
