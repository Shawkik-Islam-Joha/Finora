package com.shawkikjoha.finora.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColorScheme = lightColorScheme(
    primary = Forest, onPrimary = OnForest,
    primaryContainer = ForestContainer, onPrimaryContainer = OnForestContainer,
    secondary = Sage, tertiary = Water,
    secondaryContainer = Color(0xFFD5E8D1), onSecondaryContainer = Color(0xFF102016),
    tertiaryContainer = Color(0xFFBCEBF2), onTertiaryContainer = Color(0xFF002025),
    background = Color(0xFFF7FBF4), onBackground = Color(0xFF191D19),
    surface = Color(0xFFF7FBF4), onSurface = Color(0xFF191D19),
    surfaceVariant = Color(0xFFDFE5DA), onSurfaceVariant = Color(0xFF424941),
    outline = Color(0xFF727970)
)

private val DarkColorScheme = darkColorScheme(
    primary = NightForest, onPrimary = OnNightForest,
    primaryContainer = NightContainer, onPrimaryContainer = OnNightContainer,
    secondary = NightSage, onSecondary = Color(0xFF213525),
    secondaryContainer = Color(0xFF374B3B), onSecondaryContainer = Color(0xFFD5E8D1),
    tertiary = NightWater, onTertiary = Color(0xFF00363D),
    tertiaryContainer = Color(0xFF204E55), onTertiaryContainer = Color(0xFFBCEBF2),
    background = Color(0xFF111611), onBackground = Color(0xFFE1E5DD),
    surface = Color(0xFF111611), onSurface = Color(0xFFE1E5DD),
    surfaceVariant = Color(0xFF424941), onSurfaceVariant = Color(0xFFC2C9BE),
    outline = Color(0xFF8C9389)
)

@Composable
fun FinoraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    seed: Int? = null,
    pureBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        seed != null -> remember(seed, darkTheme) { seededScheme(seed, darkTheme) }
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    CompositionLocalProvider(LocalFinanceColors provides if (darkTheme) DarkFinance else LightFinance) {
        val colors = if (darkTheme && pureBlack) colorScheme.copy(
            background = Color.Black, surface = Color.Black, surfaceDim = Color.Black,
            surfaceContainerLowest = Color.Black,
        ) else colorScheme
        MaterialTheme(colorScheme = colors, typography = Typography, content = content)
    }
}
