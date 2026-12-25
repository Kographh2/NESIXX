package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.domain.ThemeMode

private val NesixDarkColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = PureBlack,
    primaryContainer = ElevatedDark,
    onPrimaryContainer = PureWhite,
    secondary = TextSecondaryDark,
    onSecondary = PureBlack,
    secondaryContainer = CharcoalSurface,
    onSecondaryContainer = PureWhite,
    tertiary = TextMutedDark,
    onTertiary = PureWhite,
    background = PureBlack,
    onBackground = TextPrimaryDark,
    surface = Obsidian,
    onSurface = TextPrimaryDark,
    surfaceVariant = CharcoalSurface,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = PureBlack,
    surfaceContainerLow = Obsidian,
    surfaceContainer = CharcoalSurface,
    surfaceContainerHigh = ElevatedDark,
    surfaceContainerHighest = Color(0xFF2B2B2B),
    outline = BorderDark,
    outlineVariant = Color(0xFF1F1F1F),
    error = PureWhite,
    onError = PureBlack,
)

private val NesixLightColorScheme = lightColorScheme(
    primary = PureBlack,
    onPrimary = PureWhite,
    primaryContainer = LightElevated,
    onPrimaryContainer = PureBlack,
    secondary = TextSecondaryLight,
    onSecondary = PureWhite,
    secondaryContainer = LightSurface,
    onSecondaryContainer = PureBlack,
    tertiary = TextMutedLight,
    onTertiary = PureBlack,
    background = SoftLightBg,
    onBackground = TextPrimaryLight,
    surface = SoftLightBg,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurface,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = Color(0xFFFAFAFA),
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightElevated,
    surfaceContainerHighest = Color(0xFFE3E3E3),
    outline = BorderLight,
    outlineVariant = Color(0xFFECECEC),
    error = PureBlack,
    onError = PureWhite,
)

val NesixShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun NesixTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colorScheme = if (darkTheme) NesixDarkColorScheme else NesixLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NesixTypography,
        shapes = NesixShapes,
        content = content
    )
}
