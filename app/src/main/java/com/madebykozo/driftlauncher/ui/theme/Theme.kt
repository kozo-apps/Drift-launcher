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
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.madebykozo.driftlauncher.model.ThemeMode

val DarkGridBackgroundColor = Color(0xFF111214)
val DarkGridDotColor = Color(0xFF282A30)
val DarkGridLineColor = Color(0xFF393C45)

val LightGridBackgroundColor = Color(0xFFF3F4F6)
val LightGridDotColor = Color(0xFFC2C6D0)
val LightGridLineColor = Color(0xFFA7ADBB)

private val DarkSurfaceContainerLowest = Color(0xFF0D0E10)
private val DarkSurfaceContainerLow = Color(0xFF151619)
private val DarkSurfaceContainer = Color(0xFF1A1C20)
private val DarkSurfaceContainerHigh = Color(0xFF202227)
private val DarkSurfaceContainerHighest = Color(0xFF272A30)

private val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
private val LightSurfaceContainerLow = Color(0xFFEDEEF1)
private val LightSurfaceContainer = Color(0xFFE7E8EC)
private val LightSurfaceContainerHigh = Color(0xFFE0E2E7)
private val LightSurfaceContainerHighest = Color(0xFFD8DBE2)

private val ExpressiveDarkGridColorScheme = darkColorScheme(
    primary = Color(0xFFC4B5FD),
    onPrimary = Color(0xFF241459),
    primaryContainer = Color(0xFF342668),
    onPrimaryContainer = Color(0xFFEBE4FF),
    secondary = Color(0xFF7CE8D8),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF0D443D),
    onSecondaryContainer = Color(0xFFB4F7EC),
    tertiary = Color(0xFFFFB4B4),
    onTertiary = Color(0xFF5A161D),
    tertiaryContainer = Color(0xFF6B252D),
    onTertiaryContainer = Color(0xFFFFDADA),
    background = DarkGridBackgroundColor,
    onBackground = Color(0xFFE6E8EE),
    surface = DarkGridBackgroundColor,
    onSurface = Color(0xFFE6E8EE),
    surfaceVariant = Color(0xFF22242A),
    onSurfaceVariant = Color(0xFFB2B5C0),
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = Color(0xFF7E818F),
    outlineVariant = Color(0xFF31343D),
    inverseSurface = Color(0xFFE6E8EE),
    inverseOnSurface = Color(0xFF151619),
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
    val configuration = LocalConfiguration.current

    val colorScheme = remember(darkTheme, dynamicColor, context, configuration) {
        when {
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
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}
