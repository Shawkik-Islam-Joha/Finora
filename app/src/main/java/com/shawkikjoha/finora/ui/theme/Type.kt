package com.shawkikjoha.finora.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val defaults = Typography()

val Typography = Typography(
    headlineLarge = defaults.headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    titleLarge = defaults.titleLarge.copy(fontWeight = FontWeight.Medium),
    titleMedium = defaults.titleMedium.copy(fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    bodyMedium = defaults.bodyMedium.copy(letterSpacing = 0.1.sp),
    labelLarge = defaults.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)
