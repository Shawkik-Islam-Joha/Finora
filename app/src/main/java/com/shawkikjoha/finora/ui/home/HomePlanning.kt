package com.shawkikjoha.finora.ui.home

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.budgets.label
import com.shawkikjoha.finora.ui.transactions.ActivityCalendar
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

internal fun monthToDate(today: LocalDate) = ReportPeriod(today.withDayOfMonth(1), today.plusDays(1))

internal class PlanningState(
    val cycle: BudgetProgress? = null,
    val report: FinancialReport? = null,
    val review: HealthReview? = null,
    val failed: Boolean = false,
)

@Composable
internal fun planningState(calendar: ActivityCalendar, enabled: Set<HomeSection>, retry: Int): PlanningState? {
    val repo = LocalWealth.current
    val today = calendar.today
    val period = monthToDate(today)
    return key(repo, calendar, enabled, retry) {
        remember {
            val cycles = repo.insightBudgets.timeline(calendar.zone, today).map { timeline ->
                timeline.values.find { !it.plan.archived && it.plan.period.containsDate(today) }
            }
            val analytics: Flow<FinancialReport?> = if (enabled.any { it in analysisSections || it == HomeSection.FORECAST }) {
                repo.observeAnalytics(Comparison(period, period.previous(), calendar.weekStart))
            } else flowOf(null)
            combine(cycles, analytics) { cycle, report ->
                PlanningState(cycle, report, report?.let { healthReview(it, cycle, today, false) })
            }.flowOn(Dispatchers.Default).catch { emit(PlanningState(failed = true)) }
        }.collectAsStateWithLifecycle(null).value
    }
}

@Composable
internal fun PlanningCard(
    section: HomeSection, state: PlanningState?, masked: Boolean, today: LocalDate,
    retry: () -> Unit, budgets: () -> Unit, health: () -> Unit,
) {
    Panel(stringResource(section.label()), Modifier.testTag("home-" + section.name)) {
        when {
            masked -> Text(stringResource(R.string.home_hidden_detail))
            state == null -> Text("Loading…")
            state.failed -> TextButton(retry) { Text("Unable to load. Retry") }
            section in planSections -> {
                val cycle = state.cycle
                if (cycle == null) Text("No active budget for today.")
                else {
                    val tracking = BudgetTracking(cycle, today)
                    Text(cycle.plan.period.label(), style = MaterialTheme.typography.bodySmall)
                    when (section) {
                        HomeSection.BUDGET -> {
                            Line("After rollover", cycle.adjusted.money())
                            Line("Spent", cycle.analytics.totals.expenses.money())
                            Line("Remaining", cycle.remaining.money(), true)
                        }
                        HomeSection.ALLOWANCE -> {
                            Line("Per day", tracking.dailyAllowance.money(), true)
                            Text("Across ${tracking.left} days, including today.")
                        }
                        HomeSection.WARNINGS -> {
                            val warnings = CategoryBreakdown(cycle).rows.count {
                                it.status in setOf(LimitStatus.CAUTION, LimitStatus.NEAR, LimitStatus.REACHED, LimitStatus.OVER)
                            }
                            Text(when {
                                cycle.remaining.signum() < 0 -> "Over budget by " + (-cycle.remaining).money()
                                cycle.limit.signum() == 0 -> "No spending allowance yet."
                                cycle.remaining.signum() == 0 -> "Budget fully used."
                                tracking.abovePace -> "Spending is ahead of the cycle pace."
                                else -> "No overall budget warning."
                            })
                            if (warnings > 0) Line("Category alerts", warnings.toString())
                        }
                        HomeSection.FORECAST -> {
                            val estimate = state.review?.readings?.find { it.title == "Projected cycle spending" }
                            if (estimate == null) Text("A forecast needs an unfinished cycle, a positive limit, seven elapsed days and three recorded spending days this month within the cycle.")
                            else {
                                Line("Projected spending", estimate.value, true)
                                tracking.overage?.takeIf { it.signum() > 0 }?.let { Line("Projected overage", it.money()) }
                                Text(estimate.reason, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        else -> Unit
                    }
                }
                TextButton(budgets) { Text("Manage budgets") }
            }
            else -> {
                val report = requireNotNull(state.report)
                val review = requireNotNull(state.review)
                Text(report.selected.period.label(), style = MaterialTheme.typography.bodySmall)
                when (section) {
                    HomeSection.COMPARISON -> {
                        Text("Compared with " + report.previous.period.label(), style = MaterialTheme.typography.bodySmall)
                        Line("Recorded net", report.selected.net.money())
                        Line("Previous net", report.previous.net.money())
                        if (report.previous.statements.all.lines.isEmpty() || report.selected.statements.all.lines.isEmpty())
                            Text("Missing records in one or both periods.")
                        else Line("Change", (report.selected.net - report.previous.net).money(), true)
                    }
                    HomeSection.INSIGHTS -> {
                        if (review.observations.isEmpty()) Text("No observations for these dates.")
                        review.observations.take(3).forEach { Text(it) }
                    }
                    HomeSection.HEALTH -> review.readings.filter {
                        it.title in setOf("Expense-to-income ratio", "Repayment burden", "Emergency coverage")
                    }.forEach { Line(it.title, it.value) }
                    HomeSection.RATE -> review.readings.first { it.title == "Savings rate" }.let {
                        Line("Income less expenses ÷ income", it.value, true)
                        Text(it.reason, style = MaterialTheme.typography.bodySmall)
                    }
                    else -> Unit
                }
                TextButton(health) { Text("View financial health") }
            }
        }
    }
}
