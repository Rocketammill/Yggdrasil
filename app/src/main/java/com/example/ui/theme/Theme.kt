package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class YggdrasilExtendedColors(
    val citationHighlight: Color,
    val citationBadgeContainer: Color,
    val citationBadgeContent: Color,
    val verifiedContainer: Color,
    val verifiedContent: Color,
    val hairline: Color,
    val subtleText: Color
)

private val LightExtendedColors = YggdrasilExtendedColors(
    citationHighlight = CitationHighlightLight,
    citationBadgeContainer = TerracottaSoft,
    citationBadgeContent = OnTerracottaSoft,
    verifiedContainer = SageTealSoft,
    verifiedContent = OnSageTealSoft,
    hairline = CrispDivider,
    subtleText = InkMuted
)

private val DarkExtendedColors = YggdrasilExtendedColors(
    citationHighlight = CitationHighlightDark,
    citationBadgeContainer = AmberContainerDark,
    citationBadgeContent = OnAmberContainerDark,
    verifiedContainer = MintTealContainerDark,
    verifiedContent = OnMintTealContainerDark,
    hairline = ObsidianDivider,
    subtleText = TextDarkSecondary
)

val LocalYggdrasilColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColors = lightColorScheme(
    primary = AegeanInk,
    onPrimary = Color.White,
    primaryContainer = AegeanMist,
    onPrimaryContainer = OnAegeanMist,
    secondary = TerracottaAccent,
    onSecondary = Color.White,
    secondaryContainer = TerracottaSoft,
    onSecondaryContainer = OnTerracottaSoft,
    tertiary = SageTeal,
    onTertiary = Color.White,
    tertiaryContainer = SageTealSoft,
    onTertiaryContainer = OnSageTealSoft,
    background = IvoryBackground,
    onBackground = InkPrimary,
    surface = PurePaperSurface,
    onSurface = InkPrimary,
    surfaceVariant = SoftStoneSurface,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PurePaperSurface,
    surfaceContainerLow = Color(0xFFFDFCFA),
    surfaceContainer = SoftStoneSurface,
    surfaceContainerHigh = WarmSandContainer,
    surfaceContainerHighest = Color(0xFFE1DCD2),
    outline = SubtleOutline,
    outlineVariant = CrispDivider,
    error = ErrorLight,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private val DarkColors = darkColorScheme(
    primary = SkyInk,
    onPrimary = Color(0xFF0A1D33),
    primaryContainer = DeepIndigoContainer,
    onPrimaryContainer = OnDeepIndigoContainer,
    secondary = AmberAccent,
    onSecondary = Color(0xFF331807),
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = OnAmberContainerDark,
    tertiary = MintTeal,
    onTertiary = Color(0xFF052420),
    tertiaryContainer = MintTealContainerDark,
    onTertiaryContainer = OnMintTealContainerDark,
    background = ObsidianBackground,
    onBackground = TextDarkPrimary,
    surface = ObsidianSurface,
    onSurface = TextDarkPrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = TextDarkSecondary,
    surfaceContainerLowest = Color(0xFF0D0F14),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianHighest,
    surfaceContainerHighest = Color(0xFF323946),
    outline = ObsidianOutline,
    outlineVariant = ObsidianDivider,
    error = ErrorDark,
    onError = Color(0xFF3B0907),
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

val YggdrasilShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

enum class ThemePreference { SYSTEM, LIGHT, DARK }

@Composable
fun YggdrasilTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(LocalYggdrasilColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = YggdrasilTypography,
            shapes = YggdrasilShapes,
            content = content
        )
    }
}

object YggdrasilThemeTokens {
    val extended: YggdrasilExtendedColors
        @Composable get() = LocalYggdrasilColors.current
}
