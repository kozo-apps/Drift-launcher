package com.madebykozo.driftlauncher.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.madebykozo.driftlauncher.model.ThemeMode

val DarkGridBackgroundColor = Color(0xFF1B1C20)
val DarkGridDotColor = Color(0xFF4A4D58)
val LightGridBackgroundColor = Color(0xFFF5F5F7)
val LightGridDotColor = Color(0xFFB5B9C4)

private val DarkSurfaceContainerLowest = Color(0xFF16171A)
private val DarkSurfaceContainerLow = Color(0xFF212328)
private val DarkSurfaceContainer = Color(0xFF26282F)
private val DarkSurfaceContainerHigh = Color(0xFF2E3038)
private val DarkSurfaceContainerHighest = Color(0xFF363943)

private val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
private val LightSurfaceContainerLow = Color(0xFFEFEFF3)
private val LightSurfaceContainer = Color(0xFFE9E9EE)
private val LightSurfaceContainerHigh = Color(0xFFE2E2E8)
private val LightSurfaceContainerHighest = Color(0xFFDBDCE3)

private val ExpressiveDarkGridColorScheme = darkColorScheme(
    primary = Color(0xFFC4B5FD),
    onPrimary = Color(0xFF241459),
    primaryContainer = Color(0xFF3C2A7A),
    onPrimaryContainer = Color(0xFFEBE4FF),
    secondary = Color(0xFF7CE8D8),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF0E4F47),
    onSecondaryContainer = Color(0xFFB4F7EC),
    tertiary = Color(0xFFFFB4B4),
    onTertiary = Color(0xFF5A161D),
    tertiaryContainer = Color(0xFF7A2932),
    onTertiaryContainer = Color(0xFFFFDADA),
    background = DarkGridBackgroundColor,
    onBackground = Color(0xFFF3F4F8),
    surface = DarkGridBackgroundColor,
    onSurface = Color(0xFFF3F4F8),
    surfaceVariant = Color(0xFF2B2D36),
    onSurfaceVariant = Color(0xFFC5C7D2),
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = Color(0xFF8E91A0),
    outlineVariant = Color(0xFF3E414D),
    inverseSurface = Color(0xFFF3F4F8),
    inverseOnSurface = Color(0xFF212328),
    inversePrimary = Color(0xFF5643A3),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun isDarkThemeActive(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DriftLauncherTheme(
    themeMode: ThemeMode,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val darkTheme = isDarkThemeActive(themeMode)
    val context = LocalContext.current

    val colorScheme = when {
        darkTheme && dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            dynamicDarkColorScheme(context).copy(
                background = DarkGridBackgroundColor,
                surface = DarkGridBackgroundColor,
                surfaceContainerLowest = DarkSurfaceContainerLowest,
                surfaceContainerLow = DarkSurfaceContainerLow,
                surfaceContainer = DarkSurfaceContainer,
                surfaceContainerHigh = DarkSurfaceContainerHigh,
                surfaceContainerHighest = DarkSurfaceContainerHighest
            )
        }
        darkTheme -> ExpressiveDarkGridColorScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            dynamicLightColorScheme(context).copy(
                background = LightGridBackgroundColor,
                surface = LightGridBackgroundColor,
                surfaceContainerLowest = LightSurfaceContainerLowest,
                surfaceContainerLow = LightSurfaceContainerLow,
                surfaceContainer = LightSurfaceContainer,
                surfaceContainerHigh = LightSurfaceContainerHigh,
                surfaceContainerHighest = LightSurfaceContainerHighest
            )
        }
        else -> expressiveLightColorScheme().copy(
            background = LightGridBackgroundColor,
            surface = LightGridBackgroundColor,
            surfaceContainerLowest = LightSurfaceContainerLowest,
            surfaceContainerLow = LightSurfaceContainerLow,
            surfaceContainer = LightSurfaceContainer,
            surfaceContainerHigh = LightSurfaceContainerHigh,
            surfaceContainerHighest = LightSurfaceContainerHighest
        )
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}
