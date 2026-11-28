package com.yunusemredogan.veresiye.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = LedgerEmerald,
    onPrimary = Color.White,
    primaryContainer = LedgerEmeraldContainer,
    onPrimaryContainer = LedgerOnEmeraldContainer,
    secondary = DueAmberLight,
    onSecondary = Color.White,
    secondaryContainer = DueAmberContainerLight,
    onSecondaryContainer = OnDueAmberContainerLight,
    tertiary = CollectionGreenLight,
    onTertiary = Color.White,
    tertiaryContainer = CollectionContainerLight,
    onTertiaryContainer = OnCollectionContainerLight,
    error = DebtCrimsonLight,
    onError = Color.White,
    errorContainer = DebtContainerLight,
    onErrorContainer = OnDebtContainerLight,
    background = LedgerPaperBackground,
    onBackground = LedgerInkPrimary,
    surface = LedgerPaperSurface,
    onSurface = LedgerInkPrimary,
    surfaceVariant = LedgerPaperSurfaceVariant,
    onSurfaceVariant = LedgerInkSecondary,
    outline = LedgerOutline,
    outlineVariant = LedgerOutlineVariant,
)

private val DarkColorScheme = darkColorScheme(
    primary = LedgerDarkPrimary,
    onPrimary = LedgerDarkOnPrimary,
    primaryContainer = LedgerDarkPrimaryContainer,
    onPrimaryContainer = LedgerDarkOnPrimaryContainer,
    secondary = DueAmberDark,
    onSecondary = OnDueAmberContainerDark,
    secondaryContainer = DueAmberContainerDark,
    onSecondaryContainer = OnDueAmberContainerDark,
    tertiary = CollectionGreenDark,
    onTertiary = LedgerDarkOnPrimary,
    tertiaryContainer = CollectionContainerDark,
    onTertiaryContainer = OnCollectionContainerDark,
    error = DebtCrimsonDark,
    onError = OnDebtContainerDark,
    errorContainer = DebtContainerDark,
    onErrorContainer = OnDebtContainerDark,
    background = LedgerDarkBackground,
    onBackground = LedgerDarkInkPrimary,
    surface = LedgerDarkSurface,
    onSurface = LedgerDarkInkPrimary,
    surfaceVariant = LedgerDarkSurfaceVariant,
    onSurfaceVariant = LedgerDarkInkSecondary,
    outline = LedgerDarkOutline,
    outlineVariant = LedgerDarkOutlineVariant,
)

val VeresiyeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val LocalVeresiyeColors = staticCompositionLocalOf { LightVeresiyeSemanticColors }

object VeresiyeTheme {
    val semanticColors: VeresiyeSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalVeresiyeColors.current
}

@Composable
fun VeresiyeDefteriTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkVeresiyeSemanticColors else LightVeresiyeSemanticColors

    CompositionLocalProvider(LocalVeresiyeColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VeresiyeTypography,
            shapes = VeresiyeShapes,
            content = content,
        )
    }
}
