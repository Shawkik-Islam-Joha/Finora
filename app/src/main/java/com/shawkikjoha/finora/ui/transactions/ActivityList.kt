package com.shawkikjoha.finora.ui.transactions

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.accounts.AccountHistory
import com.shawkikjoha.finora.ui.components.*
import com.shawkikjoha.finora.ui.theme.LocalFinanceColors
import com.shawkikjoha.finora.ui.theme.onSurfaceOf
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

@Composable
internal fun ActivityList(
    data: FinanceOverview,
    results: ActivityResults,
    saved: PostedTransaction?,
    model: FinanceViewModel,
    list: LazyListState,
    snackbar: SnackbarHostState,
    onAccounts: () -> Unit,
    controls: HistoryControls = model.activity,
    history: AccountHistory? = null,
) {
    val accounts = remember(data.accounts) { data.accounts.rows.associate { it.account.id to it.account } }
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    val canPost = history == null && accounts.values.any { !it.archived }
    val setup = history == null && !canPost
    val query by controls.query.collectAsStateWithLifecycle()
    val draft by controls.filterDraft.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    LifecycleResumeEffect(model) {
        model.refreshDate()
        onPauseOrDispose { }
    }
    LaunchedEffect(model) {
        while (true) {
            delay(60_000)
            model.refreshDate()
        }
    }

    // Retain scroll on navigation, rotation and routine ledger updates.
    // Queue scrolling for the next measure pass. Restoration can run during layout.
    var previous by remember { mutableStateOf(results.query) }
    LaunchedEffect(results, saved) {
        if (previous != results.query) {
            previous = results.query
            list.requestScrollToItem(0)
        }
        if (saved != null && saved in data.history) {
            val index = results.rows.indexOf(saved)
            if (index >= 0) list.requestScrollToItem(index + 1 + if (setup) 1 else 0)
            model.acknowledged()
        }
    }

    ActionList(R.string.tx_add, "add-tx", canPost, {
        focus.clearFocus()
        model.start()
    }, snackbar) { endSpace ->
        Column(Modifier.fillMaxSize()) {
            ActivityToolbar(query, controls)
            if (query.filters.active) {
                ActiveFilters(query.filters, accounts, categories, controls::filter, controls::clearFilters)
            }
            LazyColumn(
                state = list, modifier = Modifier.fillMaxWidth().weight(1f).testTag("finance-list"),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 8.dp + endSpace),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (setup) item { SetupCard(accounts.isEmpty(), onAccounts) }
                if (results.rows.isEmpty()) {
                    item {
                        if (results.query.filtered) {
                            EmptyPanel(R.drawable.ic_activity_search, R.string.activity_no_results,
                                R.string.activity_no_results_help)
                            TextButton(controls::clearFilters, modifier = Modifier.testTag("reset-activity")) {
                                Text(stringResource(R.string.activity_clear))
                            }
                        } else EmptyPanel(R.drawable.ic_activity, R.string.empty_activity, R.string.empty_activity_detail)
                    }
                } else {
                    item { ActivitySummary(results) }
                    itemsIndexed(results.rows, key = { _, row -> row.entry.id }, contentType = { i, _ -> i in results.days }) { index, row ->
                        Column {
                            results.days[index]?.let { (day, totals) ->
                                DayHeading(day, results.calendar.today, totals)
                            }
                            HistoryRow(row, accounts, row.entry.categoryId?.let { categories[it] },
                                grouped = results.days.isNotEmpty(), history = history) {
                                focus.clearFocus()
                                model.open(row)
                            }
                        }
                    }
                }
            }
        }
    }
    draft?.let { ActivityFilterDialog(data, it, controls::editFilters, controls::filter, history == null) }
}

@Composable
private fun ActivityToolbar(query: ActivityQuery, model: HistoryControls) {
    var sorting by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query.search, onValueChange = model::search,
            modifier = Modifier.weight(1f).testTag("activity-search"),
            singleLine = true, shape = MaterialTheme.shapes.extraLarge,
            leadingIcon = { Icon(painterResource(R.drawable.ic_activity_search), null) },
            label = { Text(stringResource(R.string.activity_search), maxLines = 1) },
            trailingIcon = if (query.search.isEmpty()) null else ({
                IconButton({ model.search("") }, Modifier.testTag("clear-search")) {
                    Icon(painterResource(R.drawable.ic_activity_close), stringResource(R.string.activity_clear_search))
                }
            }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        IconButton({
            focus.clearFocus()
            model.editFilters(query.filters)
        }, Modifier.testTag("activity-filters")) {
            Icon(painterResource(R.drawable.ic_activity_filter), stringResource(R.string.activity_filters),
                tint = if (query.filters.active) MaterialTheme.colorScheme.primary else LocalContentColor.current)
        }
        Box {
            IconButton({
                focus.clearFocus()
                sorting = true
            }, Modifier.testTag("activity-sort")) {
                Icon(painterResource(R.drawable.ic_activity_sort), stringResource(R.string.activity_sort))
            }
            DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }) {
                ActivitySort.entries.forEach { order ->
                    DropdownMenuItem(text = { Text(stringResource(order.label())) },
                        modifier = Modifier.testTag("sort-" + order.name),
                        trailingIcon = {
                            if (order == query.sort) Icon(painterResource(R.drawable.ic_account_check), null)
                        },
                        onClick = {
                            model.sort(order)
                            sorting = false
                        })
                }
            }
        }
    }
}

private fun ActivitySort.label() = when (this) {
    ActivitySort.NEWEST -> R.string.activity_newest
    ActivitySort.OLDEST -> R.string.activity_oldest
    ActivitySort.HIGHEST -> R.string.activity_highest
    ActivitySort.LOWEST -> R.string.activity_lowest
}

@Composable
private fun ActivitySummary(results: ActivityResults) {
    var expanded by rememberSaveable(results.query.filtered) { mutableStateOf(results.query.filtered) }
    val totals = results.totals
    val colors = LocalFinanceColors.current
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(onClick = { expanded = !expanded }, color = surface, shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("activity-summary")) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.activity_summary, results.rows.size), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall)
                Text(stringResource(results.query.sort.label()), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium)
                Icon(painterResource(R.drawable.ic_activity_expand),
                    stringResource(if (expanded) R.string.activity_hide else R.string.activity_show),
                    Modifier.rotate(if (expanded) 180f else 0f))
            }
            if (expanded) {
                HorizontalDivider()
                AmountLine(stringResource(R.string.income), totals.income.format(), colors.income.onSurfaceOf(surface))
                AmountLine(stringResource(R.string.expenses), totals.expenses.format(), colors.expense.onSurfaceOf(surface))
                AmountLine(stringResource(R.string.activity_net), totals.net.format(), LocalContentColor.current,
                    emphasized = true)
                AmountLine(stringResource(R.string.activity_transfers), Bdt.formatPoisha(totals.transfers),
                    colors.transfer.onSurfaceOf(surface))
            }
        }
    }
}

internal fun LocalDate.displayDate(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

@Composable
private fun DayHeading(day: LocalDate, today: LocalDate, totals: ActivityTotals) {
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 8.dp)) {
        val title = when (day) {
            today -> stringResource(R.string.activity_today)
            today.minusDays(1) -> stringResource(R.string.activity_yesterday)
            else -> day.displayDate()
        }
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.activity_day_totals, totals.income.format(), totals.expenses.format()),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
