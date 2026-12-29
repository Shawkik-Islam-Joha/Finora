package com.shawkikjoha.finora.ui.transactions

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.AmountLine
import com.shawkikjoha.finora.ui.theme.LocalFinanceColors
import com.shawkikjoha.finora.ui.theme.onSurfaceOf
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun markedName(name: String, archived: Boolean) =
    if (archived) stringResource(R.string.tx_archived_name, name) else name

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransactionDetails(data: FinanceOverview, state: FinanceState, model: FinanceViewModel) {
    val posted = state.selected ?: return
    val entry = posted.entry
    val source = data.accounts.rows.first { it.account.id == entry.accountId }
    val target = data.accounts.rows.firstOrNull { it.account.id == entry.destinationAccountId }
    val category = data.categories.firstOrNull { it.id == entry.categoryId }
    val kind = stringResource(entry.kind.label())
    val palette = LocalFinanceColors.current
    val colors = MaterialTheme.colorScheme
    val ink = when (entry.kind) {
        TransactionKind.INCOME -> palette.income
        TransactionKind.EXPENSE -> palette.expense
        TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT, TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN, TransactionKind.TRANSFER -> palette.transfer
    }.onSurfaceOf(colors.surfaceContainerLow)
    val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
    fun stamp(millis: Long) = formatter.format(Instant.ofEpochMilli(millis))
    var confirm by rememberSaveable { mutableStateOf(false) }
    val enabled = !state.saving && !state.loadFailed

    Dialog(onDismissRequest = model::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                TextButton(onClick = model::dismiss, enabled = !state.saving, modifier = Modifier.testTag("close-tx")) {
                    Text(stringResource(R.string.tx_close))
                }
                Text(stringResource(R.string.tx_details), style = MaterialTheme.typography.headlineSmall)
                Surface(color = colors.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AmountLine(kind, entry.amount.format(), ink, emphasized = true)
                        HorizontalDivider()
                        Detail(if (target == null) R.string.tx_account else R.string.tx_from,
                            markedName(source.account.name, source.account.archived))
                        if (target != null) {
                            Detail(R.string.tx_to, markedName(target.account.name, target.account.archived))
                        } else if (!entry.kind.principal) {
                            Detail(R.string.tx_group, category?.let { markedName(it.name, it.archived) }
                                ?: stringResource(R.string.tx_none))
                        }
                        Detail(R.string.tx_when, stamp(entry.occurredAtMillis))
                    }
                }
                val error = if (state.loadFailed) R.string.tx_load_failed else state.error
                error?.let { Text(stringResource(it), color = colors.error, modifier = Modifier.testTag("details-error")) }
                if (entry.id in data.loanLinks) Text(stringResource(R.string.loan_manage))
                else if (entry.id in data.investmentLinks) Text(stringResource(R.string.asset_manage))
                else if (entry.kind.principal) Text(stringResource(R.string.metal_manage))
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ model.edit(false) }, enabled = enabled, modifier = Modifier.testTag("edit-tx")) {
                        Text(stringResource(R.string.edit_short))
                    }
                    OutlinedButton({ model.edit(true) }, enabled = enabled, modifier = Modifier.testTag("duplicate-tx")) {
                        Text(stringResource(R.string.tx_duplicate_action))
                    }
                    TextButton({ confirm = true }, enabled = enabled, modifier = Modifier.testTag("delete-tx")) {
                        Text(stringResource(R.string.tx_delete), color = colors.error)
                    }
                }
                posted.description?.let { Detail(R.string.tx_description, it) }
                HorizontalDivider()
                Detail(R.string.tx_created, stamp(posted.createdAtMillis))
                Detail(R.string.tx_updated, stamp(posted.updatedAtMillis))
            }
        }
        if (confirm) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text(stringResource(R.string.tx_confirm_delete)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AmountLine(kind, entry.amount.format(), LocalContentColor.current, emphasized = true)
                        Text(stamp(entry.occurredAtMillis))
                        category?.let { Text(it.name) }
                        posted.description?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        HorizontalDivider()
                        Text(stringResource(R.string.tx_impact), style = MaterialTheme.typography.titleSmall)
                        Impact(source, entry.amount, increase = entry.kind != TransactionKind.INCOME)
                        if (target != null) Impact(target, entry.amount, increase = false)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirm = false
                        model.delete()
                    }, enabled = enabled, modifier = Modifier.testTag("confirm-delete-tx")) {
                        Text(stringResource(R.string.tx_delete), color = colors.error)
                    }
                },
                dismissButton = {
                    TextButton({ confirm = false }, modifier = Modifier.testTag("cancel-delete-tx")) {
                        Text(stringResource(android.R.string.cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun Detail(label: Int, value: String) = Detail(stringResource(label), value)

@Composable
private fun Detail(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(value)
    }
}

@Composable
private fun Impact(row: AccountBalance, amount: Bdt, increase: Boolean) {
    val after = try {
        if (increase) row.balance + amount else row.balance - amount
    } catch (_: ArithmeticException) {
        null
    }
    Detail(row.account.name, after?.let { stringResource(R.string.tx_route, row.balance.format(), it.format()) }
        ?: stringResource(R.string.balance_overflow))
}
