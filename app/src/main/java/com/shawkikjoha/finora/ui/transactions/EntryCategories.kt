package com.shawkikjoha.finora.ui.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.categories.*

internal val LocalEntryCategories = staticCompositionLocalOf<CategoryRepository> { error("Missing category repository") }

@Composable
internal fun EntryCategories(
    history: List<PostedTransaction>, categories: List<Category>, kind: CategoryKind,
    close: () -> Unit, choose: (String?) -> Unit,
) {
    val repository = LocalEntryCategories.current
    val model = viewModel<CategoriesViewModel>(key = "entry-categories") { CategoriesViewModel(repository) }
    val state by model.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val recent = remember(history, categories) {
        val active = categories.associateBy { it.id }
        history.asSequence().mapNotNull { active[it.entry.categoryId] }.distinctBy { it.id }.take(3).toList()
    }
    val matches = categories.filter { it.name.contains(query.trim(), ignoreCase = true) }
    val top = if (query.isBlank()) recent else emptyList()
    LaunchedEffect(state.reveal) {
        val saved = state.reveal ?: return@LaunchedEffect
        model.revealed(saved)
        choose(saved.id)
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.imePadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = close) { Text(stringResource(android.R.string.cancel)) }
                    TextButton(onClick = { model.select(kind); model.edit(null) },
                        modifier = Modifier.testTag("entry-create")) { Text(stringResource(R.string.add_category)) }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("entry-search"),
                    singleLine = true, label = { Text(stringResource(R.string.entry_search)) })
                key(query) {
                    LazyColumn(Modifier.fillMaxWidth().testTag("tx-options")) {
                        if (query.isBlank()) item {
                            ListItem(headlineContent = { Text(stringResource(R.string.tx_none)) },
                                modifier = Modifier.testTag("option-").clickable { choose(null) })
                        }
                        if (top.isNotEmpty()) item { GroupLabel(R.string.entry_recent) }
                        items(top, key = { it.id }) { Option(it, choose) }
                        if (top.isNotEmpty() && matches.size > top.size) item { GroupLabel(R.string.entry_other) }
                        items(matches - top.toSet(), key = { it.id }) { Option(it, choose) }
                        if (matches.isEmpty()) item { GroupLabel(R.string.entry_empty) }
                    }
                }
            }
        }
    }
    state.action?.let {
        CategoryDialog(it, state.issue, state.saving, model::change, model::submit) { model.show(null) }
    }
}

@Composable
private fun GroupLabel(label: Int) {
    Text(stringResource(label), Modifier.padding(12.dp), style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun Option(category: Category, choose: (String?) -> Unit) {
    ListItem(headlineContent = { Text(category.name) }, leadingContent = { CategoryAvatar(category) },
        modifier = Modifier.testTag("option-" + category.id).clickable { choose(category.id) })
}
