package com.shawkikjoha.finora.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.FeaturePage
import com.shawkikjoha.finora.R
import java.time.YearMonth
import java.time.format.DateTimeFormatter

internal fun HomeSection.label() = when (this) {
    HomeSection.BUDGET -> R.string.home_card_budget
    HomeSection.ALLOWANCE -> R.string.home_card_allowance
    HomeSection.WARNINGS -> R.string.home_card_warnings
    HomeSection.FORECAST -> R.string.home_card_forecast
    HomeSection.COMPARISON -> R.string.home_card_comparison
    HomeSection.HEALTH -> R.string.home_card_health
    HomeSection.INSIGHTS -> R.string.home_card_insights
    HomeSection.RATE -> R.string.home_card_rate
    HomeSection.SAVING -> R.string.card_saving
    HomeSection.GOALS -> R.string.card_goals
    HomeSection.DEPOSITS -> R.string.card_deposits
    HomeSection.DEBT -> R.string.card_debt
    HomeSection.WEALTH -> R.string.card_wealth
    HomeSection.QUICK -> R.string.home_quick
    HomeSection.FLOW -> R.string.home_cash_flow
    HomeSection.SPENDING -> R.string.home_spending
    HomeSection.CHART -> R.string.home_daily
    HomeSection.ACCOUNTS -> R.string.home_accounts
    HomeSection.RECENT -> R.string.recent_activity
}

private fun Period.label() = when (this) {
    Period.MONTH -> R.string.activity_month
    Period.LAST_MONTH -> R.string.activity_last_month
    Period.YEAR -> R.string.activity_year
    Period.ALL -> R.string.activity_all_time
    Period.CUSTOM -> R.string.home_custom_month
}

@Composable
internal fun PeriodSelector(selection: Selection, tag: String, change: (Selection) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    var custom by rememberSaveable { mutableStateOf(false) }
    Box {
        TextButton({ choosing = true }, Modifier.testTag(tag)) {
            Text(selection.month?.format(DateTimeFormatter.ofPattern("MMM uuuu")) ?: stringResource(selection.period.label()))
            Icon(painterResource(R.drawable.ic_activity_expand), stringResource(R.string.home_period))
        }
        DropdownMenu(choosing, onDismissRequest = { choosing = false }) {
            Period.entries.forEach { period ->
                DropdownMenuItem(
                    text = { Text(stringResource(period.label())) },
                    modifier = Modifier.testTag("period-" + period.name),
                    trailingIcon = { if (selection.period == period) Icon(painterResource(R.drawable.ic_account_check), null) },
                    onClick = {
                        choosing = false
                        if (period == Period.CUSTOM) custom = true else change(Selection(period))
                    },
                )
            }
        }
    }
    if (custom) {
        val now = YearMonth.now()
        var year by rememberSaveable { mutableIntStateOf(selection.month?.year ?: now.year) }
        AlertDialog(
            onDismissRequest = { custom = false },
            title = { Text(stringResource(R.string.home_custom_month)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ year-- }, enabled = year > 1900) {
                            Icon(painterResource(R.drawable.ic_category_back), stringResource(R.string.home_previous_year))
                        }
                        Text(year.toString(), style = MaterialTheme.typography.titleLarge)
                        IconButton({ year++ }, enabled = year < now.year) {
                            Icon(painterResource(R.drawable.ic_category_next), stringResource(R.string.home_next_year))
                        }
                    }
                    for (row in 0..3) {
                        Row {
                            for (col in 1..3) {
                                val month = YearMonth.of(year, row * 3 + col)
                                TextButton({
                                    change(Selection(Period.CUSTOM, month))
                                    custom = false
                                }, Modifier.weight(1f).testTag("month-" + month.monthValue), enabled = month <= now) {
                                    Text(month.format(DateTimeFormatter.ofPattern("MMM")))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ custom = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@Composable
internal fun HomeSettingsDialog(draft: HomeSettings, state: HomeState, model: HomeViewModel) {
    val close = { model.customize(null) }
    FeaturePage(close, dirty = draft != state.settings, busy = state.saving) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close, enabled = !state.saving) {
                        Icon(painterResource(R.drawable.ic_activity_close), stringResource(android.R.string.cancel))
                    }
                    TextButton({ model.customize(HomeSettings(masked = draft.masked)) },
                        Modifier.testTag("home-reset"), enabled = !state.saving) {
                        Text(stringResource(R.string.home_reset))
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.home_customize), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.home_sections), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.home_layout_help), style = MaterialTheme.typography.bodyMedium)
                    draft.order.forEachIndexed { index, section ->
                        key(section) {
                            val enabled = section !in draft.disabled
                            val name = stringResource(section.label())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.weight(1f).heightIn(min = 48.dp).testTag("section-" + section.name)
                                    .toggleable(enabled, role = Role.Checkbox) { checked ->
                                        model.customize(draft.copy(disabled =
                                            if (checked) draft.disabled - section else draft.disabled + section))
                                    }, verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(enabled, null, Modifier.padding(end = 12.dp))
                                    Text(name)
                                }
                                IconButton({ model.customize(draft.move(section, -1)) },
                                    Modifier.testTag("up-" + section.name), enabled = index > 0) {
                                    Icon(painterResource(R.drawable.ic_home_up), stringResource(R.string.home_up, name))
                                }
                                IconButton({ model.customize(draft.move(section, 1)) },
                                    Modifier.testTag("down-" + section.name), enabled = index < draft.order.lastIndex) {
                                    Icon(painterResource(R.drawable.ic_home_up), stringResource(R.string.home_down, name),
                                        Modifier.rotate(180f))
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                    Text(stringResource(R.string.home_count), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (number in listOf(3, 5, 10)) {
                            FilterChip(draft.recent == number, { model.customize(draft.copy(recent = number)) },
                                label = { Text(number.toString()) }, modifier = Modifier.testTag("count-$number"))
                        }
                    }
                    HorizontalDivider()
                    Text(stringResource(R.string.home_default), style = MaterialTheme.typography.titleMedium)
                    PeriodSelector(draft.default, "home-default") { model.customize(draft.copy(default = it)) }
                    Text(stringResource(R.string.home_period_description), style = MaterialTheme.typography.bodySmall)
                }
                if (state.failed) Text(stringResource(R.string.home_save_error), color = MaterialTheme.colorScheme.error)
                Button({ model.save(draft) }, Modifier.fillMaxWidth().testTag("home-save"), enabled = !state.saving) {
                    Text(stringResource(R.string.save_account))
                }
            }
        }
    }
}
