package com.shawkikjoha.finora.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.ui.components.AmountLine
import com.shawkikjoha.finora.ui.theme.*
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FinanceLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun amountsUseTheTrailingEdgeOrWrapBelowTheLabel() {
        val large = Bdt(Long.MIN_VALUE).format()
        compose.setContent {
            FinoraTheme(darkTheme = true, dynamicColor = false) {
                Column(Modifier.width(240.dp).testTag("panel")) {
                    val ink = MaterialTheme.colorScheme.onSurface
                    AmountLine("Cash", "৳1.00", ink, Modifier.testTag("short"))
                    val density = LocalDensity.current.density
                    CompositionLocalProvider(LocalDensity provides Density(density, 1.8f)) {
                        AmountLine("Reserve", large, ink, Modifier.testTag("long"))
                    }
                }
            }
        }
        val panel = compose.onNodeWithTag("panel").fetchSemanticsNode().boundsInRoot
        val short = compose.onNodeWithTag("short").fetchSemanticsNode().boundsInRoot
        val label = compose.onNodeWithText("Reserve").fetchSemanticsNode().boundsInRoot
        val amount = compose.onNodeWithTag("long").assertTextEquals(large).assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(short.right >= panel.right - 1f)
        assertTrue(amount.top >= label.bottom)
        assertTrue(amount.height > short.height)
    }

    @Test fun semanticColorsStayReadableOnLightDarkAndTintedSurfaces() {
        for (palette in listOf(LightFinance, DarkFinance)) {
            val roles = listOf(palette.income, palette.expense, palette.transfer,
                palette.savings, palette.archived, palette.warning)
            for (surface in listOf(Color.White, Color.Black, Color(0xFFBACBFF), Color(0xFF374B3B))) {
                for (role in roles) {
                    val fg = role.onSurfaceOf(surface).luminance() + .05f
                    val bg = surface.luminance() + .05f
                    assertTrue(maxOf(fg, bg) / minOf(fg, bg) >= 4.5f)
                }
            }
        }
    }
}
