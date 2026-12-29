package com.shawkikjoha.finora.ui.categories

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.transactions.FinanceHost
import com.shawkikjoha.finora.ui.transactions.HistoryRow

@Composable
internal fun CategoryHistory(id: String, repository: TransactionRepository, close: () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            FinanceHost(repository, Modifier.fillMaxSize()) { data, state, model, snackbar ->
                val category = data.categories.find { it.id == id }
                val accounts = remember(data.accounts) { data.accounts.rows.associate { it.account.id to it.account } }
                val rows = remember(data.history, id) { data.history.filter { it.entry.categoryId == id } }
                val total = remember(rows) { rows.fold(Bdt.ZERO) { sum, row -> sum + row.entry.amount } }
                LaunchedEffect(state.saved) { if (state.saved != null) model.acknowledged() }
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (category != null) CategoryAvatar(category)
                        Text(category?.name.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = close) { Text(stringResource(android.R.string.ok)) }
                    }
                    Text(stringResource(R.string.category_count, rows.size))
                    val label = if (category?.kind == CategoryKind.INCOME) R.string.income else R.string.expenses
                    Text(stringResource(label) + " · " + total.format(), style = MaterialTheme.typography.titleMedium)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(rows, key = { it.entry.id }) { row ->
                            HistoryRow(row, accounts, category) { model.open(row) }
                        }
                    }
                    SnackbarHost(snackbar)
                }
            }
        }
    }
}
