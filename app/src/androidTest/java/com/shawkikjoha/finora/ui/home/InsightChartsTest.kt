package com.shawkikjoha.finora.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test

class InsightChartsTest {
    @get:Rule val compose = createComposeRule()
    private val day = LocalDate.of(2024, 12, 15)
    private val zone = ZoneId.of("Asia/Dhaka")
    private val data = InsightSeries.build(day, zone, listOf(
        CashFlowRow(TransactionKind.INCOME, 10000, null, "cash", day.atStartOfDay(zone).toInstant().toEpochMilli()),
        CashFlowRow(TransactionKind.EXPENSE, 2500, null, "cash", day.atStartOfDay(zone).toInstant().toEpochMilli()),
        CashFlowRow(TransactionKind.EXPENSE, 1500, null, "cash", day.minusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli()),
    ), emptyMap())

    @Test fun plottedSelectionAndAccessibleStepsStayInSync() {
        compose.setContent { FinoraTheme { MonthlyBars(data, false) } }
        compose.onNodeWithTag("chart-selected-value").assertTextEquals("৳75.00")
        compose.onNodeWithTag("chart-previous").performClick()
        compose.onNodeWithTag("chart-selected-value").assertTextEquals("-৳15.00")
        compose.onNodeWithTag("cash-flow-plot").performTouchInput { click(Offset(width * .05f, height * .5f)) }
        compose.onNodeWithTag("chart-selected-value").assertTextEquals("৳0.00")
        compose.onNodeWithTag("chart-previous").assertIsNotEnabled()
        compose.onNodeWithTag("cash-flow-plot").performTouchInput {
            swipe(Offset(width * .1f, height * .5f), Offset(width * .95f, height * .5f))
        }
        compose.onNodeWithTag("chart-selected-value").assertTextEquals("৳75.00")
        compose.onNodeWithTag("chart-next").assertIsNotEnabled()
        compose.onNodeWithText("BDT").assertExists()
    }

    @Test fun expandedValuesAndLargeTextSurviveThemeChanges() {
        val dark = mutableStateOf(false)
        val dynamic = mutableStateOf(false)
        compose.setContent {
            FinoraTheme(darkTheme = dark.value, dynamicColor = dynamic.value) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    Column(Modifier.width(340.dp).verticalScroll(rememberScrollState())) {
                        MonthlyBars(data, false)
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Expand Cash flow").performClick()
        compose.onNodeWithContentDescription("Collapse Cash flow").assertExists()
        compose.runOnIdle { dark.value = true; dynamic.value = true }
        compose.onNodeWithTag("chart-selected-value").assertTextEquals("৳75.00")
        compose.onNodeWithTag("chart-previous").performScrollTo().performClick()
        compose.onNodeWithTag("chart-selected-value").assertTextEquals("-৳15.00")
        compose.onNodeWithContentDescription("Collapse Cash flow").assertExists()
    }
}
