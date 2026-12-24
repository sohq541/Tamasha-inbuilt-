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

private val DarkColorScheme =
  darkColorScheme(
    primary = TamashaCrimsonBright,
    onPrimary = Color.White,
    primaryContainer = TamashaCrimsonContainer,
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = TamashaAmberSoft,
    onSecondary = Color(0xFF1F1300),
    secondaryContainer = TamashaAmberContainer,
    onSecondaryContainer = Color(0xFFFDE68A),
    background = TamashaNavy,
    onBackground = TamashaDarkText,
    surface = TamashaNavySurface,
    onSurface = TamashaDarkText,
    surfaceVariant = TamashaNavyContainer,
    onSurfaceVariant = TamashaDarkTextMuted,
    surfaceContainerLowest = Color(0xFF0B1220),
    surfaceContainerLow = TamashaNavy,
    surfaceContainer = TamashaNavySurface,
    surfaceContainerHigh = TamashaNavyContainer,
    surfaceContainerHighest = TamashaNavyContainerHigh,
    outline = TamashaDarkOutline,
    outlineVariant = Color(0xFF23324D),
  )

private val LightColorScheme =
  lightColorScheme(
    primary = TamashaCrimson,
    onPrimary = Color.White,
    primaryContainer = TamashaLightCrimsonContainer,
    onPrimaryContainer = Color(0xFF4C0519),
    secondary = TamashaAmber,
    onSecondary = Color(0xFF291800),
    secondaryContainer = TamashaLightAmberContainer,
    onSecondaryContainer = Color(0xFF451A03),
    background = TamashaLightBackground,
    onBackground = TamashaLightText,
    surface = TamashaLightSurface,
    onSurface = TamashaLightText,
    surfaceVariant = TamashaLightContainer,
    onSurfaceVariant = TamashaLightTextMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F6FA),
    surfaceContainer = TamashaLightContainer,
    surfaceContainerHigh = TamashaLightContainerHigh,
    surfaceContainerHighest = Color(0xFFD7E0EA),
    outline = TamashaLightOutline,
    outlineVariant = Color(0xFFE2E8F0),
  )

private val TamashaShapes =
  Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = TamashaShapes,
    content = content,
  )
}
