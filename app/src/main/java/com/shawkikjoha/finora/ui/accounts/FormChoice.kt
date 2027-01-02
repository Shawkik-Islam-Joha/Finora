package com.shawkikjoha.finora.ui.accounts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.components.ChoiceChip

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FormChoice(
    title: String,
    values: List<Pair<String, String>>,
    current: String?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    enabled: Boolean = true,
    choose: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    val selection = values.firstOrNull { it.first == current }?.second
    var open by remember(title) { mutableStateOf(false) }
    val pick: (String) -> Unit = { id ->
        open = false
        choose(id)
    }
    Column(modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val style = MaterialTheme.typography.labelLarge
            // Reserve both chip insets plus a little room for font rounding.
            val fits = compact && values.size in 2..3 && values.all { (_, name) ->
                val pixels = measurer.measure(name, style, softWrap = false).size.width
                with(density) { pixels.toDp() } + 36.dp <= (width - 6.dp * (values.size - 1)) / values.size
            }
            if (fits) {
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    values.forEach { (id, label) ->
                        ChoiceChip(label, id == current, Modifier.weight(1f)) { pick(id) }
                    }
                }
            } else {
                OutlinedButton(
                    onClick = { focus.clearFocus(); open = true },
                    enabled = enabled && values.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("choice-$title")
                        .semantics { contentDescription = title; stateDescription = selection ?: "No selection" },
                    shape = MaterialTheme.shapes.small,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(selection ?: if (values.isEmpty()) "None available" else "Choose",
                        Modifier.weight(1f), textAlign = TextAlign.Center)
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = open)
                }
                if (values.size > 16) {
                    if (open) AlertDialog(
                        onDismissRequest = { open = false },
                        title = { Text(title) },
                        text = { Column { LongChoiceList(values, current, pick) } },
                        confirmButton = { TextButton({ open = false }) { Text("Cancel") } },
                    )
                } else {
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.width(width)) {
                        values.forEach { (id, name) ->
                            DropdownMenuItem(
                                text = { Text(name) },
                                onClick = { pick(id) },
                                modifier = Modifier.testTag("option-$title-$id").semantics { selected = current == id },
                                trailingIcon = if (current == id) ({ Text("✓") }) else null,
                            )
                        }
                    }
                }
            }
        }
    }
}
