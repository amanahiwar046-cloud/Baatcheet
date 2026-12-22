package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.ThemeMode

@Immutable
data class ChatPalette(
    val outgoingBubble: Color,
    val incomingBubble: Color,
    val readTick: Color,
    val queuedAmber: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onlineDot: Color
)

private val LightChatPalette = ChatPalette(
    outgoingBubble = OutgoingBubbleLight,
    incomingBubble = IncomingBubbleLight,
    readTick = ReadTickLight,
    queuedAmber = QueuedAmber,
    danger = DangerCoral,
    dangerContainer = DangerCoralContainer,
    onlineDot = Color(0xFF1FA474)
)

private val DarkChatPalette = ChatPalette(
    outgoingBubble = OutgoingBubbleDark,
    incomingBubble = IncomingBubbleDark,
    readTick = MintPrimaryDark,
    queuedAmber = AmberTertiaryDark,
    danger = Color(0xFFF27D77),
    dangerContainer = Color(0xFF4C1F1D),
    onlineDot = Color(0xFF4CE0A8)
)

val LocalChatPalette = staticCompositionLocalOf { LightChatPalette }

private val DarkColorScheme = darkColorScheme(
    primary = MintPrimaryDark,
    onPrimary = MintOnPrimaryDark,
    primaryContainer = MintContainerDark,
    onPrimaryContainer = MintOnContainerDark,
    secondary = TealSecondaryDark,
    onSecondary = MintOnPrimaryDark,
    secondaryContainer = TealContainerDark,
    onSecondaryContainer = MintOnContainerDark,
    tertiary = AmberTertiaryDark,
    onTertiary = Color(0xFF311E00),
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = Color(0xFFFFDEAA),
    background = PineBackgroundDark,
    onBackground = PineOnBackgroundDark,
    surface = PineSurfaceDark,
    onSurface = PineOnBackgroundDark,
    surfaceVariant = PineSurfaceVariantDark,
    onSurfaceVariant = PineOnSurfaceVariantDark,
    outline = PineOutlineDark,
    outlineVariant = PineOutlineVariantDark,
    error = Color(0xFFF27D77),
    errorContainer = Color(0xFF4C1F1D)
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldPrimaryContainer,
    onPrimaryContainer = EmeraldOnPrimaryContainer,
    secondary = TealSecondary,
    onSecondary = TealOnSecondary,
    secondaryContainer = TealSecondaryContainer,
    onSecondaryContainer = TealOnSecondaryContainer,
    tertiary = AmberTertiary,
    onTertiary = AmberOnTertiary,
    tertiaryContainer = AmberTertiaryContainer,
    onTertiaryContainer = AmberOnTertiaryContainer,
    background = LinenBackground,
    onBackground = LinenOnBackground,
    surface = LinenSurface,
    onSurface = LinenOnBackground,
    surfaceVariant = LinenSurfaceVariant,
    onSurfaceVariant = LinenOnSurfaceVariant,
    outline = LinenOutline,
    outlineVariant = LinenOutlineVariant,
    error = DangerCoral,
    errorContainer = DangerCoralContainer
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BaatCheetTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val chatPalette = if (darkTheme) DarkChatPalette else LightChatPalette

    CompositionLocalProvider(LocalChatPalette provides chatPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
