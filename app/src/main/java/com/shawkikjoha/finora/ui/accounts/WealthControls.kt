package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.components.ChoiceLabel

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.ui.components.ActionList

@Composable
internal fun WealthList(
    title: Int, tag: String, show: Boolean, add: () -> Unit,
    modifier: Modifier = Modifier, content: LazyListScope.() -> Unit,
) {
    ActionList(title, tag, show, add, remember { SnackbarHostState() }) { space ->
        LazyColumn(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = space + 12.dp), content = content)
    }
}

internal fun String.wholeWithin(limit: Int): Int? = latinDigits()
    .takeIf { it.isNotEmpty() && it.all { digit -> digit in '0'..'9' } }
    ?.toIntOrNull()?.takeIf { it in 1..limit }

@Composable
internal fun CountField(label: String, text: String, limit: Int = 1200, update: (String) -> Unit) {
    val value = text.wholeWithin(limit)
    val warning = stringResource(R.string.wealth_range, limit)
    OutlinedTextField(text, { if (it.length <= 10) update(it) },
        Modifier.fillMaxWidth().testTag(label), singleLine = true, label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isError = value == null,
        supportingText = if (value == null) ({ Text(warning) }) else null,
        leadingIcon = {
            val description = stringResource(R.string.wealth_decrease, label)
            IconButton({ value?.let { update((it - 1).toString()) } }, enabled = value != null && value > 1,
                modifier = Modifier.size(48.dp).semantics { contentDescription = description }) { Text("−") }
        },
        trailingIcon = {
            val description = stringResource(R.string.wealth_increase, label)
            IconButton({ value?.let { update((it + 1).toString()) } }, enabled = value != null && value < limit,
                modifier = Modifier.size(48.dp).semantics { contentDescription = description }) { Text("+") }
        })
}

@Composable
internal fun LongChoiceList(values: List<Pair<String, String>>, selected: String?, choose: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(values, query) {
        if (query.isBlank()) values else values.filter { it.second.contains(query.trim(), ignoreCase = true) }
    }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Search choices") })
    if (filtered.isEmpty()) Text("No matching choices")
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
        items(filtered, key = { it.first }) { (id, name) ->
            FilterChip(selected == id, { choose(id) }, { ChoiceLabel(name) }, Modifier.fillMaxWidth())
        }
    }
}
