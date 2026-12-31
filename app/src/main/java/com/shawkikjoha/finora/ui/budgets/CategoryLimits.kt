package com.shawkikjoha.finora.ui.budgets

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.currencyStyle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.AmountLine
import com.shawkikjoha.finora.ui.components.WealthProgress
import java.math.BigInteger
import java.time.ZoneId
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

internal val limitSaver = mapSaver<Map<String, CategoryLimit>>(
    save = { limits -> limits.mapValues { (_, rule) ->
        longArrayOf(rule.units, rule.caution.toLong(), rule.near.toLong())
    } },
    restore = { saved -> saved.mapValues { (_, value) ->
        val a = value as LongArray
        CategoryLimit(a[0], a[1].toInt(), a[2].toInt())
    } },
)

private fun Category.label() = name + if (archived) " · Archived" else ""
private fun Long.display(relative: Boolean) = if (relative) Bdt(this).decimal() + "%" else Bdt(this).displayAmount()

@Composable
internal fun LimitEditor(
    choices: Map<String, Category>, limits: Map<String, CategoryLimit>, relative: Boolean,
    capacity: Long, busy: Boolean, update: (Map<String, CategoryLimit>) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val free = capacity.toBigInteger() - limits.allocatedUnits()
    Text("Category limits", style = MaterialTheme.typography.titleMedium)
    Text(if (relative) "Assign shares of the spending limit. They adjust with income."
        else "Lower one limit to free up funds for another. Expenses can still exceed a limit.",
        style = MaterialTheme.typography.bodySmall)
    if (free.signum() >= 0) AmountLine("Unallocated", free.toLong().display(relative), LocalContentColor.current)
    for ((id, limit) in limits) {
        val category = choices[id]
        OutlinedCard(onClick = { selected = id }, enabled = !busy, modifier = Modifier.testTag("limit-edit-$id")) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                AmountLine(category?.label() ?: "Unavailable category", limit.units.display(relative), LocalContentColor.current)
                Text("Warn at ${limit.caution}% and ${limit.near}%", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    val available = choices.values.filter { !it.archived && it.id !in limits }
    OutlinedButton({ picking = true }, Modifier.fillMaxWidth().testTag("limit-add"),
        enabled = !busy && available.isNotEmpty() && free.signum() > 0) { Text("Add category limit") }
    if (picking) {
        var query by rememberSaveable { mutableStateOf("") }
        AlertDialog(onDismissRequest = { picking = false }, title = { Text("Expense category") }, text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("Search categories") }, singleLine = true)
                val matches = available.filter { it.name.contains(query.trim(), ignoreCase = true) }
                if (matches.isEmpty()) Text("No matching categories")
                LazyColumn(Modifier.heightIn(max = 320.dp).testTag("limit-options")) {
                    items(matches, key = { it.id }) { category ->
                        TextButton({ selected = category.id; picking = false },
                            Modifier.fillMaxWidth().testTag("limit-option-" + category.id)) {
                            Text(category.name, Modifier.weight(1f))
                        }
                    }
                }
            }
        }, confirmButton = { TextButton({ picking = false }) { Text("Cancel") } })
    }
    selected?.let { id ->
        val old = limits[id]
        val category = choices[id]
        val maximum = free + (old?.units ?: 0L).toBigInteger()
        LimitDialog(category, old, maximum, relative, { selected = null }) { rule ->
            update(if (rule == null) limits - id else limits + (id to rule))
            selected = null
        }
    }
}

@Composable
private fun LimitDialog(category: Category?, old: CategoryLimit?, maximum: BigInteger, relative: Boolean,
                        cancel: () -> Unit, apply: (CategoryLimit?) -> Unit) {
    var value by rememberSaveable { mutableStateOf(old?.let { Bdt(it.units).decimal() }.orEmpty()) }
    var caution by rememberSaveable { mutableStateOf((old?.caution ?: 70).toString()) }
    var near by rememberSaveable { mutableStateOf((old?.near ?: 90).toString()) }
    val units = Bdt.parseOrNull(value)?.poisha
    val low = caution.toIntOrNull()
    val high = near.toIntOrNull()
    val valid = low != null && high != null && low in 1..98 && high in (low + 1)..99
    // Allow a partial reduction when several categories must shrink together.
    val fits = units != null && units > 0 && (units.toBigInteger() <= maximum || (old != null && units < old.units))
    AlertDialog(onDismissRequest = cancel, title = { Text(category?.label() ?: "Unavailable category") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (category?.archived != false) Text("Remove this limit or restore the category to edit it.")
                else {
                    Text("Available here · " + maximum.max(BigInteger.ZERO).toLong().display(relative))
                    OutlinedTextField(value, { value = it }, Modifier.testTag("limit-value"),
                        label = { Text(if (relative) "Share of budget (%)" else "Limit (${currencyStyle.mark})") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = !fits && value.isNotBlank())
                    if (!fits && value.isNotBlank()) Text("Enter a positive limit within the available amount.",
                        color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(caution, { caution = it }, Modifier.testTag("limit-caution"),
                        label = { Text("Caution (%)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(near, { near = it }, Modifier.testTag("limit-near"),
                        label = { Text("Near limit (%)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    if (!valid) Text("Use whole percentages from 1 to 99, with caution first.",
                        color = MaterialTheme.colorScheme.error)
                }
                if (old != null) {
                    var removing by remember { mutableStateOf(false) }
                    TextButton({ removing = true }) { Text("Remove limit", color = MaterialTheme.colorScheme.error) }
                    if (removing) AlertDialog(onDismissRequest = { removing = false },
                        title = { Text("Remove category limit?") },
                        confirmButton = { com.shawkikjoha.finora.ui.components.HoldToConfirm { apply(null) } },
                        dismissButton = { TextButton({ removing = false }) { Text("Cancel") } })
                }
            }
        }, confirmButton = {
            TextButton({ apply(CategoryLimit(requireNotNull(units), requireNotNull(low), requireNotNull(high))) },
                Modifier.testTag("limit-apply"), enabled = valid && fits && category?.archived == false) { Text("Apply") }
        }, dismissButton = { TextButton(cancel) { Text("Cancel") } })
}

@Composable
internal fun CategorySummary(progress: BudgetProgress, choices: Map<String, Category>,
                             repo: BudgetRepository, zone: ZoneId) {
    val report = remember(progress) { CategoryBreakdown(progress) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    Card(Modifier.fillMaxWidth().testTag("category-summary")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Category spending", style = MaterialTheme.typography.titleMedium)
            if (report.unallocated.signum() < 0) {
                AmountLine("Allocated above available limit", displayPoisha(report.unallocated.abs()),
                    MaterialTheme.colorScheme.error)
            } else AmountLine("Unallocated limit", displayPoisha(report.unallocated), LocalContentColor.current)
            AmountLine("Spent without a limit", displayPoisha(report.unbudgeted), LocalContentColor.current)
            if (progress.plan.limits.isEmpty() && !progress.plan.archived) {
                Text("Edit the budget to assign limits to expense categories.", style = MaterialTheme.typography.bodySmall)
            }
            if (report.rows.isNotEmpty()) Text("Select a category for spending history.",
                style = MaterialTheme.typography.bodySmall)
            for (row in report.rows) {
                val name = choices[row.id]?.label() ?: "Uncategorized"
                HorizontalDivider()
                Surface(onClick = { selected = row.id.orEmpty() },
                    color = androidx.compose.ui.graphics.Color.Transparent,
                    modifier = Modifier.testTag("category-spending-" + row.id.orEmpty())) {
                    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AmountLine(name, displayPoisha(row.spent), LocalContentColor.current, emphasized = true)
                        val limit = row.limit
                        val status = row.status
                        if (limit == null || status == null) {
                            Text("No limit", style = MaterialTheme.typography.bodySmall)
                        } else {
                            val colors = MaterialTheme.colorScheme
                            val (label, icon, ink) = when (status) {
                                LimitStatus.HEALTHY -> Triple("Healthy", R.drawable.ic_account_check, colors.primary)
                                LimitStatus.CAUTION -> Triple("Caution", R.drawable.ic_home_up, colors.tertiary)
                                LimitStatus.NEAR -> Triple("Near limit", R.drawable.ic_home_up, colors.error)
                                LimitStatus.REACHED -> Triple("Limit reached", R.drawable.ic_category_tag, colors.error)
                                LimitStatus.OVER -> Triple("Over budget", R.drawable.ic_activity_close, colors.error)
                                LimitStatus.NO_INCOME -> Triple("Zero limit", R.drawable.ic_category_tag, colors.secondary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(icon), null, Modifier.size(18.dp), tint = ink)
                                Spacer(Modifier.width(6.dp))
                                AmountLine(label, "Limit " + displayPoisha(limit), ink)
                            }
                            if (limit.signum() > 0) {
                                val ratio = row.spent.toDouble() / limit.toDouble()
                                WealthProgress(name + " · " + label, ratio, ink)
                            }
                            val delta = limit - row.spent
                            val usage = if (limit.signum() > 0)
                                (row.spent * 100.toBigInteger() / limit).toString() + "% used · " else ""
                            Text(usage + displayPoisha(delta.abs()) + if (delta.signum() < 0) " over" else " left",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
    selected?.let { selectedId ->
        val id = selectedId.takeIf { it.isNotEmpty() }
        AlertDialog(onDismissRequest = { selected = null },
            title = { Text(choices[id]?.label() ?: "Uncategorized") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Spending by cycle · start day " + progress.plan.cycleDay)
                    for (offset in 0L..3L) {
                        val period = ReportPeriod.monthly(progress.plan.month.minusMonths(offset), progress.plan.cycleDay)
                        val amount by remember(repo, period, zone, id) {
                            repo.analytics(period, zone).map {
                                displayPoisha(it.categories[id]?.expenses ?: BigInteger.ZERO)
                            }.catch { emit("Unavailable") }
                        }.collectAsStateWithLifecycle("…")
                        AmountLine(period.label(), amount, LocalContentColor.current)
                    }
                }
            }, confirmButton = { TextButton({ selected = null }) { Text("Close") } })
    }
}
