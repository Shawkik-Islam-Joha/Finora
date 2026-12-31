package com.shawkikjoha.finora.ui.categories

import com.shawkikjoha.finora.ui.theme.onSurfaceOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.shawkikjoha.finora.domain.TransactionRepository
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.Category
import com.shawkikjoha.finora.domain.CategoryKind
import com.shawkikjoha.finora.domain.CategoryRepository
import com.shawkikjoha.finora.ui.components.*

@Composable
internal fun CategoriesRoute(repository: CategoryRepository, transactions: TransactionRepository, modifier: Modifier = Modifier) {
    val model = viewModel<CategoriesViewModel> { CategoriesViewModel(repository) }
    val state by model.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    selected?.let { CategoryHistory(it, transactions) { selected = null } }
    val data = state.rows
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            state.loadFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.category_load_failed))
                TextButton(onClick = model::load) { Text(stringResource(R.string.retry_load)) }
            }
            data == null -> CircularProgressIndicator()
            else -> CategoryList(
                state, data.filter { it.kind == state.kind && it.archived == state.archived }, model, { selected = it },
            )
        }
    }
    state.action?.let { action ->
        CategoryDialog(action, state.issue, state.saving, model::change, model::submit) { model.show(null) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryList(state: CategoriesState, rows: List<Category>, model: CategoriesViewModel, history: (String) -> Unit) {
    val snackbar = rememberSaveFeedback(model.feedback)
    ActionList(R.string.add_category, "add-category", !state.archived, { model.edit(null) }, snackbar) { endSpace ->
        Column {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (kind in listOf(CategoryKind.EXPENSE, CategoryKind.INCOME)) {
                    FilterChip(
                        selected = state.kind == kind, modifier = Modifier.weight(1f),
                        onClick = { model.select(kind) },
                        label = { Text(stringResource(if (kind == CategoryKind.INCOME) R.string.income else R.string.expenses)) },
                    )
                }
                FilterChip(
                    selected = state.archived, modifier = Modifier.weight(1f),
                    onClick = model::toggleArchived,
                    label = { Text(stringResource(R.string.archived_accounts)) },
                    leadingIcon = {
                        val icon = if (state.archived) R.drawable.ic_account_check else R.drawable.ic_category_archive
                        Icon(painterResource(icon), null, Modifier.size(18.dp))
                    },
                )
            }
            key(state.kind, state.archived) {
                val listState = rememberLazyListState()
                // Keyed lists preserve the old first row, even after an insertion above it.
                // Wait for Room to emit the saved value before looking up its new position.
                LaunchedEffect(state.reveal, rows) {
                    val saved = state.reveal ?: return@LaunchedEffect
                    val index = rows.indexOf(saved)
                    if (index >= 0) {
                        listState.requestScrollToItem(index)
                        model.revealed(saved)
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("category-list"),
                    contentPadding = PaddingValues(bottom = 12.dp + endSpace),
                ) {
                    if (rows.isEmpty()) item {
                        val message = if (state.archived) R.string.category_empty_archive else R.string.category_empty
                        Box(Modifier.padding(16.dp)) { EmptyPanel(R.drawable.ic_category_tag, message) }
                    }
                    items(rows, key = { it.id }) { category ->
                        CategoryRow(
                            category,
                            history = { history(category.id) },
                            edit = { model.edit(category) },
                            archive = { model.show(CategoryAction.Archive(category)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(category: Category, history: () -> Unit, edit: () -> Unit, archive: () -> Unit) {
    val action = if (category.archived) R.string.category_restore_action else R.string.category_archive_action
    val icon = if (category.archived) R.drawable.ic_category_restore else R.drawable.ic_category_archive
    ListItem(
        modifier = Modifier.testTag("category-" + category.id).clickable(
            onClickLabel = stringResource(if (category.archived) R.string.restore_account else R.string.edit_category),
            onClick = if (category.archived) archive else edit,
        ),
        headlineContent = { Text(category.name) },
        leadingContent = { CategoryAvatar(category) },
        trailingContent = {
            Row {
                IconButton(onClick = history, modifier = Modifier.testTag("category-history-" + category.id)) {
                    Icon(painterResource(R.drawable.ic_activity), stringResource(R.string.category_history, category.name))
                }
                IconButton(onClick = archive) {
                    Icon(painterResource(icon), stringResource(action, category.name))
                }
            }
        },
    )
}

@Composable
internal fun CategoryAvatar(category: Category) {
    Surface(
        shape = CircleShape,
        color = category.colorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (category.colorArgb == null) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.onSurfaceOf(Color(category.colorArgb)),
    ) {
        Icon(painterResource(category.symbol().icon), null, Modifier.padding(10.dp))
    }
}
