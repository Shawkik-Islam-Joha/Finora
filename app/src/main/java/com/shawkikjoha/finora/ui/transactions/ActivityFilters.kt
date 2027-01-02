package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.ui.theme.baseCurrency
import com.shawkikjoha.finora.ui.components.ChoiceLabel

import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.currencyStyle

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.FeaturePage
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.DayPicker
import java.time.LocalDate

@Composable
internal fun ActiveFilters(
    filters: ActivityFilters,
    accounts: Map<String, Account>,
    categories: Map<String, Category>,
    apply: (ActivityFilters) -> Unit,
    clear: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(clear, modifier = Modifier.testTag("clear-filters")) { Text(stringResource(R.string.activity_clear)) }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val f = filters
            f.kind?.let { Chip(stringResource(it.label()), "kind") { apply(f.copy(kind = null)) } }
            if (f.period != PeriodFilter.ALL) {
                val date = if (f.period == PeriodFilter.CUSTOM) {
                    stringResource(R.string.activity_limits, requireNotNull(f.start).displayDate(), requireNotNull(f.end).displayDate())
                } else stringResource(f.period.label())
                Chip(date, "period") { apply(f.copy(period = PeriodFilter.ALL, start = null, end = null)) }
            }
            f.min?.let {
                Chip(stringResource(R.string.activity_at_least, it.displayAmount()), "min") { apply(f.copy(minimum = "")) }
            }
            f.max?.let {
                Chip(stringResource(R.string.activity_at_most, it.displayAmount()), "max") { apply(f.copy(maximum = "")) }
            }
            if (f.accountScope != AccountScope.ALL) {
                Chip(stringResource(f.accountScope.label()), "scope") { apply(f.copy(accountScope = AccountScope.ALL)) }
            }
            f.accounts.forEach { id ->
                accounts[id]?.let {
                    Chip(markedName(it.name, it.archived), "account-$id") { apply(f.copy(accounts = f.accounts - id)) }
                }
            }
            if (f.categoryScope != CategoryScope.ALL) {
                Chip(stringResource(f.categoryScope.label()), "category-scope") { apply(f.copy(categoryScope = CategoryScope.ALL)) }
            }
            f.categories.forEach { id ->
                categories[id]?.let {
                    Chip(markedName(it.name, it.archived), "category-$id") { apply(f.copy(categories = f.categories - id)) }
                }
            }
        }
    }
}

@Composable
private fun Chip(name: String, tag: String, remove: () -> Unit) {
    InputChip(selected = true, onClick = remove, label = { Text(name) },
        modifier = Modifier.testTag("remove-$tag"),
        trailingIcon = {
            Icon(painterResource(R.drawable.ic_activity_close), stringResource(R.string.activity_remove, name),
                Modifier.size(16.dp))
        })
}

@Composable
internal fun ActivityFilterDialog(
    data: FinanceOverview,
    f: ActivityFilters,
    update: (ActivityFilters?) -> Unit,
    apply: (ActivityFilters) -> Unit,
    showAccounts: Boolean,
) {
    val close = { update(null) }
    FeaturePage(close) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.imePadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close, Modifier.testTag("cancel-filters")) {
                        Icon(painterResource(R.drawable.ic_activity_close), stringResource(android.R.string.cancel))
                    }
                    TextButton({ update(ActivityFilters()) }, Modifier.testTag("reset-filters")) {
                        Text(stringResource(R.string.activity_reset))
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.activity_filters), style = MaterialTheme.typography.headlineSmall)
                    Options(R.string.activity_type) {
                        Option(stringResource(R.string.activity_all), "kind-all", f.kind == null) { update(f.copy(kind = null)) }
                        TransactionKind.entries.forEach { kind ->
                            Option(stringResource(kind.label()), "kind-" + kind.name, f.kind == kind) {
                                update(f.copy(kind = kind))
                            }
                        }
                    }
                    Options(R.string.activity_range) {
                        PeriodFilter.entries.forEach { period ->
                            Option(stringResource(period.label()), "date-" + period.name, f.period == period) {
                                val today = LocalDate.now()
                                update(if (period == PeriodFilter.CUSTOM) f.copy(period = period,
                                    start = f.start ?: today, end = f.end ?: today)
                                else f.copy(period = period, start = null, end = null))
                            }
                        }
                    }
                    if (f.period == PeriodFilter.CUSTOM) {
                        DateField(R.string.activity_start, "start", requireNotNull(f.start)) { update(f.copy(start = it)) }
                        DateField(R.string.activity_end, "end", requireNotNull(f.end)) { update(f.copy(end = it)) }
                        if (!f.validDates) Text(stringResource(R.string.activity_dates_error), color = MaterialTheme.colorScheme.error)
                    }
                    Text(stringResource(R.string.tx_amount).replace("BDT", baseCurrency.name), style = MaterialTheme.typography.titleSmall)
                    LimitField(R.string.activity_minimum, "min", f.minimum, !f.validAmounts) { update(f.copy(minimum = it)) }
                    LimitField(R.string.activity_maximum, "max", f.maximum, !f.validAmounts) { update(f.copy(maximum = it)) }
                    if (!f.validAmounts) Text(stringResource(R.string.activity_amount_error), color = MaterialTheme.colorScheme.error)
                    if (showAccounts) {
                        Column {
                            Options(R.string.nav_accounts) {
                                AccountScope.entries.forEach { scope ->
                                    Option(stringResource(scope.label()), "scope-" + scope.name, f.accountScope == scope) {
                                        update(f.copy(accountScope = scope))
                                    }
                                }
                            }
                            Options {
                                data.accounts.rows.forEach { row ->
                                    val account = row.account
                                    Option(markedName(account.name, account.archived), "account-" + account.id, account.id in f.accounts) {
                                        update(f.copy(accounts = f.accounts.toggle(account.id)))
                                    }
                                }
                            }
                        }
                    }
                    Options(R.string.categories) {
                        CategoryScope.entries.forEach { scope ->
                            Option(stringResource(scope.label()), "categories-" + scope.name, f.categoryScope == scope) {
                                update(f.copy(categoryScope = scope, categories = if (scope == CategoryScope.UNCATEGORIZED)
                                    emptySet() else f.categories))
                            }
                        }
                    }
                    for (kind in CategoryKind.entries) {
                        Options(if (kind == CategoryKind.INCOME) R.string.income else R.string.expenses) {
                            data.categories.filter { it.kind == kind }.forEach { category ->
                                Option(markedName(category.name, category.archived), "category-" + category.id,
                                    category.id in f.categories) {
                                    update(f.copy(categories = f.categories.toggle(category.id),
                                        categoryScope = if (f.categoryScope == CategoryScope.UNCATEGORIZED)
                                            CategoryScope.ALL else f.categoryScope))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Button({
                    apply(f.copy(minimum = f.minimum.trim(), maximum = f.maximum.trim()))
                }, modifier = Modifier.fillMaxWidth().testTag("apply-filters"), enabled = f.validAmounts && f.validDates) {
                    Text(stringResource(R.string.activity_apply))
                }
            }
        }
    }
}

private fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Options(label: Int? = null, content: @Composable FlowRowScope.() -> Unit) {
    Column {
        if (label != null) Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowScope.Option(name: String, tag: String, selected: Boolean, click: () -> Unit) {
    FilterChip(selected, click, label = { ChoiceLabel(name) }, modifier = Modifier.weight(1f).testTag("filter-$tag"))
}

@Composable
private fun DateField(label: Int, tag: String, date: LocalDate, choose: (LocalDate) -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    OutlinedButton({ show = true }, modifier = Modifier.fillMaxWidth().testTag("filter-$tag")) {
        Text(stringResource(label) + "  " + date.displayDate())
    }
    if (show) DayPicker(date, { show = false }) {
        choose(it)
        show = false
    }
}

@Composable
private fun LimitField(label: Int, tag: String, value: String, error: Boolean, change: (String) -> Unit) {
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth().testTag("filter-$tag"),
        label = { Text(stringResource(label)) }, prefix = { Text(currencyStyle.prefix) }, isError = error, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

private fun PeriodFilter.label() = when (this) {
    PeriodFilter.ALL -> R.string.activity_all_time
    PeriodFilter.TODAY -> R.string.activity_today
    PeriodFilter.YESTERDAY -> R.string.activity_yesterday
    PeriodFilter.LAST_7 -> R.string.activity_7
    PeriodFilter.LAST_30 -> R.string.activity_30
    PeriodFilter.THIS_WEEK -> R.string.activity_week
    PeriodFilter.LAST_WEEK -> R.string.activity_last_week
    PeriodFilter.THIS_MONTH -> R.string.activity_month
    PeriodFilter.LAST_MONTH -> R.string.activity_last_month
    PeriodFilter.THIS_YEAR -> R.string.activity_year
    PeriodFilter.CUSTOM -> R.string.activity_custom
}

private fun AccountScope.label() = when (this) {
    AccountScope.ALL -> R.string.activity_all
    AccountScope.ACTIVE -> R.string.activity_active
    AccountScope.ARCHIVED -> R.string.activity_archived
}

private fun CategoryScope.label() = when (this) {
    CategoryScope.ALL -> R.string.activity_all
    CategoryScope.CATEGORIZED -> R.string.activity_categorized
    CategoryScope.UNCATEGORIZED -> R.string.tx_none
}
