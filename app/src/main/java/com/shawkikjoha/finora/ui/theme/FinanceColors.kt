package com.shawkikjoha.finora.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.LocalContentColor
import com.shawkikjoha.finora.domain.Bdt

@Immutable
internal data class FinanceColors(
    val income: Color,
    val expense: Color,
    val transfer: Color,
    val savings: Color,
    val archived: Color,
    val warning: Color,
)

internal val LightFinance = FinanceColors(
    Color(0xFF16794B), Color(0xFFBA1A1A), Color(0xFF2859B8),
    Color(0xFF6750A4), Color(0xFF60646C), Color(0xFF895000),
)
internal val DarkFinance = FinanceColors(
    Color(0xFF79DFAC), Color(0xFFFFB4AB), Color(0xFFAEC6FF),
    Color(0xFFD0BCFF), Color(0xFFC4C7CF), Color(0xFFFFCC80),
)
internal val LocalFinanceColors = staticCompositionLocalOf { LightFinance }

// Dynamic Material surfaces vary with the wallpaper. Keep a readable hue on each.
internal fun Color.onSurfaceOf(surface: Color): Color {
    val background = surface.luminance() + 0.05f
    var candidate = this
    val end = if (background >= 0.23f) Color.Black else Color.White
    for (step in 1..10) {
        val ink = candidate.luminance() + 0.05f
        if (maxOf(ink, background) >= 4.5f * minOf(ink, background)) return candidate
        candidate = androidx.compose.ui.graphics.lerp(this, end, step / 10f)
    }
    return end
}

@Composable
internal fun balanceColor(amount: Bdt, surface: Color, role: Color = LocalContentColor.current): Color {
    val ink = if (amount < Bdt.ZERO) LocalFinanceColors.current.expense else role
    return ink.onSurfaceOf(surface)
}
