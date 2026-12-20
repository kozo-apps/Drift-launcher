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

private val AmoledSurfaceContainerLowest = Color.Black
private val AmoledSurfaceContainerLow = Color(0xFF0A0A0D)
private val AmoledSurfaceContainer = Color(0xFF121216)
private val AmoledSurfaceContainerHigh = Color(0xFF1A1A20)
private val AmoledSurfaceContainerHighest = Color(0xFF23232B)

private val ExpressiveAmoledDarkColorScheme = darkColorScheme(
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
    background = Color.Black,
    onBackground = Color(0xFFF5F4FA),
    surface = Color.Black,
    onSurface = Color(0xFFF5F4FA),
    surfaceVariant = Color(0xFF1D1C24),
    onSurfaceVariant = Color(0xFFC6C4D0),
    surfaceContainerLowest = AmoledSurfaceContainerLowest,
    surfaceContainerLow = AmoledSurfaceContainerLow,
    surfaceContainer = AmoledSurfaceContainer,
    surfaceContainerHigh = AmoledSurfaceContainerHigh,
    surfaceContainerHighest = AmoledSurfaceContainerHighest,
    outline = Color(0xFF8F8D9B),
    outlineVariant = Color(0xFF33323D),
    inverseSurface = Color(0xFFF5F4FA),
    inverseOnSurface = Color(0xFF1A1A20),
    inversePrimary = Color(0xFF5643A3),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun isDarkThemeActive(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.AMOLED_DARK -> true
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
                background = Color.Black,
                surface = Color.Black,
                surfaceContainerLowest = AmoledSurfaceContainerLowest,
                surfaceContainerLow = AmoledSurfaceContainerLow,
                surfaceContainer = AmoledSurfaceContainer,
                surfaceContainerHigh = AmoledSurfaceContainerHigh,
                surfaceContainerHighest = AmoledSurfaceContainerHighest
            )
        }
        darkTheme -> ExpressiveAmoledDarkColorScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            dynamicLightColorScheme(context)
        }
        else -> expressiveLightColorScheme()
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}
