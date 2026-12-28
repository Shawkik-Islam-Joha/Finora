package com.shawkikjoha.finora.ui.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

@Composable
internal fun CategoriesRoute(repository: CategoryRepository, modifier: Modifier = Modifier) {
    val model = viewModel<CategoriesViewModel> { CategoriesViewModel(repository) }
    val state by model.state.collectAsStateWithLifecycle()
    val data = state.rows
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            state.loadFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.category_load_failed))
                TextButton(onClick = model::load) { Text(stringResource(R.string.retry_load)) }
            }
            data == null -> CircularProgressIndicator()
            else -> CategoryList(
                state, data.filter { it.kind == state.kind && it.archived == state.archived }, model,
            )
        }
    }
    state.action?.let { action ->
        CategoryDialog(action, state.issue, state.saving, model::change, model::submit) { model.show(null) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryList(state: CategoriesState, rows: List<Category>, model: CategoriesViewModel) {
    Box(Modifier.fillMaxSize()) {
        Column {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (kind in listOf(CategoryKind.EXPENSE, CategoryKind.INCOME)) {
                    FilterChip(
                        selected = state.kind == kind,
                        onClick = { model.select(kind) },
                        label = { Text(stringResource(if (kind == CategoryKind.INCOME) R.string.income else R.string.expenses)) },
                    )
                }
                FilterChip(
                    selected = state.archived,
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
                        listState.scrollToItem(index)
                        model.revealed(saved)
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("category-list"),
                    contentPadding = PaddingValues(bottom = 96.dp),
                ) {
                    if (rows.isEmpty()) item {
                        val message = if (state.archived) R.string.category_empty_archive else R.string.category_empty
                        Text(stringResource(message), Modifier.padding(24.dp))
                    }
                    items(rows, key = { it.id }) { category ->
                        CategoryRow(
                            category,
                            edit = { model.edit(category) },
                            archive = { model.show(CategoryAction.Archive(category)) },
                        )
                    }
                }
            }
        }
        if (!state.archived) {
            ExtendedFloatingActionButton(
                onClick = { model.edit(null) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("add-category"),
                icon = { Icon(painterResource(R.drawable.ic_account_plus), null) },
                text = { Text(stringResource(R.string.add_category)) },
            )
        }
    }
}

@Composable
private fun CategoryRow(category: Category, edit: () -> Unit, archive: () -> Unit) {
    val action = if (category.archived) R.string.category_restore_action else R.string.category_archive_action
    val icon = if (category.archived) R.drawable.ic_category_restore else R.drawable.ic_category_archive
    ListItem(
        modifier = Modifier.testTag("category-" + category.id).clickable(
            onClickLabel = stringResource(if (category.archived) R.string.restore_account else R.string.edit_category),
            onClick = if (category.archived) archive else edit,
        ),
        headlineContent = { Text(category.name) },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = category.colorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (category.colorArgb == null) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
            ) {
                Icon(painterResource(category.symbol().icon), null, Modifier.padding(10.dp))
            }
        },
        trailingContent = {
            IconButton(onClick = archive) {
                Icon(painterResource(icon), stringResource(action, category.name))
            }
        },
    )
}
