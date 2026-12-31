package com.shawkikjoha.finora.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

// Pack whole labels first, then share spare width across each row.
@Composable
internal fun ChoiceRows(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxWidth()) { children, constraints ->
        val gap = 6.dp.roundToPx()
        val width = constraints.maxWidth
        val rows = mutableListOf<List<Int>>()
        val sizes = children.map { it.maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(width) }
        var start = 0
        var used = 0
        for (i in sizes.indices) {
            if (i > start && used + gap + sizes[i] > width) {
                rows.add((start until i).toList())
                start = i
                used = 0
            }
            used += sizes[i] + if (i == start) 0 else gap
        }
        if (start < children.size) rows.add((start until children.size).toList())
        // Avoid a single full-width Custom chip after four shorter ranges.
        if (rows.size > 1 && rows.last().size == 1) {
            val previous = rows[rows.lastIndex - 1]
            val last = rows.last().single()
            if (previous.size >= 3 && sizes[previous.last()] + gap + sizes[last] <= width) {
                rows[rows.lastIndex - 1] = previous.dropLast(1)
                rows[rows.lastIndex] = listOf(previous.last(), last)
            }
        }
        val measured = rows.map { row ->
            val spare = width - gap * (row.size - 1) - row.sumOf { sizes[it] }
            val equal = (width - gap * (row.size - 1)) / row.size
            val even = row.all { sizes[it] <= equal }
            row.mapIndexed { index, i ->
                val w = if (even) equal + if (index == 0) (width + gap) % row.size else 0
                    else sizes[i] + spare / row.size + if (index < spare % row.size) 1 else 0
                children[i].measure(Constraints.fixedWidth(w))
            }
        }
        layout(width, measured.sumOf { row -> row.maxOf { it.height } }) {
            var y = 0
            for (row in measured) {
                val h = row.maxOf { it.height }
                var x = 0
                for (child in row) {
                    child.placeRelative(x, y + (h - child.height) / 2)
                    x += child.width + gap
                }
                y += h
            }
        }
    }
}

@Composable
internal fun ChoiceChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilterChip(selected, onClick, { ChoiceLabel(label) }, modifier)
}

@Composable
internal fun ChoiceLabel(label: String) {
    Text(label, Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
}
