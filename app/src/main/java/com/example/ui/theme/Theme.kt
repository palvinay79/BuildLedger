package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

@Immutable
data class SemanticColors(
    val paid: Color,
    val paidContainer: Color,
    val partial: Color,
    val partialContainer: Color,
    val unpaid: Color,
    val unpaidContainer: Color
)

val LocalSemanticColors = staticCompositionLocalOf {
    SemanticColors(
        paid = PaidGreenLight,
        paidContainer = PaidGreenContainerLight,
        partial = PartialAmberLight,
        partialContainer = PartialAmberContainerLight,
        unpaid = UnpaidRedLight,
        unpaidContainer = UnpaidRedContainerLight
    )
}

private val LightColorScheme = lightColorScheme(
    primary = TerracottaPrimaryLight,
    onPrimary = OnTerracottaLight,
    primaryContainer = TerracottaContainerLight,
    onPrimaryContainer = OnTerracottaContainerLight,
    secondary = BlueprintSecondaryLight,
    onSecondary = OnBlueprintLight,
    secondaryContainer = BlueprintContainerLight,
    onSecondaryContainer = OnBlueprintContainerLight,
    tertiary = BrassTertiaryLight,
    onTertiary = OnBrassLight,
    tertiaryContainer = BrassContainerLight,
    onTertiaryContainer = OnBrassContainerLight,
    background = LimestoneBackgroundLight,
    onBackground = OnLimestoneLight,
    surface = SurfaceLight,
    onSurface = OnLimestoneLight,
    surfaceVariant = SurfaceContainerLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = TerracottaPrimaryDark,
    onPrimary = OnTerracottaDark,
    primaryContainer = TerracottaContainerDark,
    onPrimaryContainer = OnTerracottaContainerDark,
    secondary = BlueprintSecondaryDark,
    onSecondary = OnBlueprintDark,
    secondaryContainer = BlueprintContainerDark,
    onSecondaryContainer = OnBlueprintContainerDark,
    tertiary = BrassTertiaryDark,
    onTertiary = OnBrassDark,
    tertiaryContainer = BrassContainerDark,
    onTertiaryContainer = OnBrassContainerDark,
    background = DraftingBackgroundDark,
    onBackground = OnDraftingDark,
    surface = SurfaceDark,
    onSurface = OnDraftingDark,
    surfaceVariant = SurfaceContainerDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

@Composable
fun BuildLedgerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) {
        SemanticColors(
            paid = PaidGreenDark,
            paidContainer = PaidGreenContainerDark,
            partial = PartialAmberDark,
            partialContainer = PartialAmberContainerDark,
            unpaid = UnpaidRedDark,
            unpaidContainer = UnpaidRedContainerDark
        )
    } else {
        SemanticColors(
            paid = PaidGreenLight,
            paidContainer = PaidGreenContainerLight,
            partial = PartialAmberLight,
            partialContainer = PartialAmberContainerLight,
            unpaid = UnpaidRedLight,
            unpaidContainer = UnpaidRedContainerLight
        )
    }

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BuildLedgerTypography,
            shapes = BuildLedgerShapes,
            content = content
        )
    }
}
