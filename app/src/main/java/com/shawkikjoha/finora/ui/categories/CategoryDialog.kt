package com.shawkikjoha.finora.ui.categories

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.Category
import com.shawkikjoha.finora.domain.CategoryIssue
import com.shawkikjoha.finora.domain.CategoryKind
import com.shawkikjoha.finora.ui.components.ColorPicker

internal data class CategorySymbol(val key: String, val icon: Int, val label: Int)

private val symbols = listOf(
    CategorySymbol("tag", R.drawable.ic_category_tag, R.string.category_icon_tag),
    CategorySymbol("work", R.drawable.ic_category_work, R.string.category_icon_work),
    CategorySymbol("book", R.drawable.ic_category_book, R.string.category_icon_book),
    CategorySymbol("food", R.drawable.ic_category_food, R.string.category_icon_food),
    CategorySymbol("bus", R.drawable.ic_category_bus, R.string.category_icon_bus),
    CategorySymbol("bag", R.drawable.ic_category_bag, R.string.category_icon_bag),
    CategorySymbol("bolt", R.drawable.ic_category_bolt, R.string.category_icon_bolt),
    CategorySymbol("health", R.drawable.ic_category_health, R.string.category_icon_health),
    CategorySymbol("gift", R.drawable.ic_category_gift, R.string.category_icon_gift),
    CategorySymbol("heart", R.drawable.ic_category_heart, R.string.category_icon_heart),
    CategorySymbol("play", R.drawable.ic_category_play, R.string.category_icon_play),
    CategorySymbol("money", R.drawable.ic_account_money, R.string.category_icon_money),
    CategorySymbol("bank", R.drawable.ic_account_bank, R.string.category_icon_bank),
    CategorySymbol("home", R.drawable.ic_home, R.string.category_icon_home),
)

internal fun Category.symbol() = symbols.find { it.key == iconKey } ?: symbols.first()

@Composable
internal fun CategoryDialog(
    action: CategoryAction,
    issue: CategoryIssue?,
    saving: Boolean,
    change: (Category) -> Unit,
    submit: () -> Unit,
    dismiss: () -> Unit,
) {
    val editor = action as? CategoryAction.Edit
    val target = (action as? CategoryAction.Archive)?.category
    val button = when {
        target == null -> R.string.save_account
        target.archived -> R.string.restore_account
        else -> R.string.archive_account
    }
    val title = when {
        editor == null -> if (target?.archived == true) R.string.category_restore_title else R.string.category_archive_title
        editor.original == null -> R.string.add_category
        else -> R.string.edit_category
    }
    var discard by rememberSaveable { mutableStateOf(false) }
    val close: () -> Unit = {
        if (!saving) {
            val dirty = editor != null && editor.draft != (editor.original ?: Category(
                editor.draft.id, "", editor.draft.kind,
            ))
            if (dirty) discard = true else dismiss()
        }
    }
    val scroll = rememberScrollState()
    LaunchedEffect(issue) { if (issue != null) scroll.scrollTo(0) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (target != null) {
                    val message = if (target.archived) R.string.category_restore_message else R.string.category_archive_message
                    Text(stringResource(message, target.name))
                }
                if (issue != null) {
                    val message = when (issue) {
                        CategoryIssue.NAME -> R.string.category_invalid
                        CategoryIssue.CHANGED -> R.string.category_changed
                        CategoryIssue.DUPLICATE -> R.string.category_duplicate
                        CategoryIssue.STORAGE -> R.string.account_save_failed
                    }
                    Text(stringResource(message), color = MaterialTheme.colorScheme.error)
                }
                if (editor != null) CategoryForm(editor.draft, issue, change)
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = !saving, modifier = Modifier.testTag("confirm-category")) {
                Text(stringResource(if (saving) R.string.account_saving else button))
            }
        },
        dismissButton = {
            TextButton(onClick = close, enabled = !saving) { Text(stringResource(android.R.string.cancel)) }
        },
    )
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(stringResource(R.string.discard_title)) },
            confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.discard)) } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text(stringResource(R.string.keep_editing)) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryForm(draft: Category, issue: CategoryIssue?, change: (Category) -> Unit) {
    val label = if (draft.kind == CategoryKind.INCOME) R.string.income_label else R.string.expense_label
    Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    OutlinedTextField(
        value = draft.name,
        onValueChange = { change(draft.copy(name = it)) },
        label = { Text(stringResource(R.string.category_name)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        isError = issue == CategoryIssue.NAME || issue == CategoryIssue.DUPLICATE,
        modifier = Modifier.fillMaxWidth().testTag("category-name"),
    )
    Text(stringResource(R.string.account_icon), style = MaterialTheme.typography.titleSmall)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        symbols.forEach { symbol ->
            val selected = draft.symbol() == symbol
            Box(
                Modifier.size(48.dp).testTag("category-icon-" + symbol.key)
                    .selectable(selected, role = Role.RadioButton) { change(draft.copy(iconKey = symbol.key)) },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    val description = stringResource(R.string.icon_description, stringResource(symbol.label))
                    Icon(painterResource(symbol.icon), description, Modifier.padding(9.dp))
                }
            }
        }
    }
    ColorPicker(draft.colorArgb) { change(draft.copy(colorArgb = it)) }
}
