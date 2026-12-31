package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.displayCurrency

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.FeaturePage
import com.shawkikjoha.finora.ui.budgets.label
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

private class HealthState(val review: HealthReview? = null, val confirmed: HealthReview? = null,
                          val failed: Boolean = false)

@Composable
internal fun HealthScreen(period: ReportPeriod, today: LocalDate, zone: ZoneId, close: () -> Unit) {
    val repo = LocalWealth.current
    var retry by remember { mutableIntStateOf(0) }
    val last = period.endExclusive.minusDays(1)
    val comparison = Comparison(period, period.previous(), DayOfWeek.MONDAY)
    val state = key(repo, period, zone, today, retry) {
        remember {
            combine(repo.observeAnalytics(comparison), repo.insightBudgets.timelineThrough(zone, today, last)) { report, cycles ->
                val cycle = cycles.values.find { it.plan.period.containsDate(last) }
                val review = healthReview(report, cycle, today, false)
                HealthState(review, if (review.emptyExpenses) healthReview(report, cycle, today, true) else null)
            }.flowOn(Dispatchers.Default).catch { emit(HealthState(failed = true)) }
        }.collectAsStateWithLifecycle(HealthState()).value
    }
    // Confirmation describes this exact snapshot. Never carry it into a new range or ledger revision.
    var confirmed by remember(state) { mutableStateOf(false) }
    val review = if (confirmed) state.confirmed else state.review
    FeaturePage(close) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Financial health", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(close, Modifier.testTag("health-close")) { Text("Close") }
            }
            LazyColumn(Modifier.fillMaxSize().testTag("health-list"),
                contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text(period.label(), style = MaterialTheme.typography.titleMedium)
                    Text("Compared with " + comparison.previous.label(), style = MaterialTheme.typography.bodySmall)
                    Text("Based on local records. Missing entries can affect these figures.",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (review == null) {
                    item {
                        if (state.failed) TextButton({ retry++ }) { Text("Could not load financial health. Retry") }
                        else CircularProgressIndicator()
                    }
                    return@LazyColumn
                }
                if (review.emptyExpenses) item {
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(if (confirmed) "Zero spending confirmed for this view."
                                else "No expense entries. Did you spend nothing during these dates?")
                            TextButton({ confirmed = !confirmed }, Modifier.testTag("health-confirm")) {
                                Text(if (confirmed) "Undo confirmation" else "Confirm zero spending")
                            }
                        }
                    }
                }
                if (review.observations.isNotEmpty()) item {
                    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Smart insights", style = MaterialTheme.typography.titleMedium)
                            review.observations.forEachIndexed { i, note ->
                                if (i > 0) HorizontalDivider()
                                Text(note.displayCurrency(), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                items(review.readings) { reading ->
                    AnalysisPanel(reading.title) {
                        Text(reading.value.displayCurrency(), Modifier.testTag("health-" + reading.title),
                            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                        Text(reading.reason.displayCurrency(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item { Text("Goal progress", style = MaterialTheme.typography.titleMedium) }
                if (review.goals.isEmpty()) item { Text("No goal balances at either boundary.") }
                items(review.goals) { goal ->
                    AnalysisPanel(goal.name) {
                        Metric("Opening", goal.before.money())
                        Metric("Closing", goal.after.money())
                        Metric("Current target", goal.target.displayAmount())
                        Metric("Closing ÷ target", goal.after.rateOf(goal.target.poisha.toBigInteger()) ?: "Unavailable")
                    }
                }
            }
        }
    }
}
