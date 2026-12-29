package com.shawkikjoha.finora.ui.components

import com.shawkikjoha.finora.ui.theme.onSurfaceOf
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R

private val accents = listOf(
    null to R.string.accent_auto,
    0xFF006B58.toInt() to R.string.accent_teal,
    0xFF355CAD.toInt() to R.string.accent_blue,
    0xFF7647A7.toInt() to R.string.accent_violet,
    0xFFA03762.toInt() to R.string.accent_rose,
    0xFF945006.toInt() to R.string.accent_amber,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorPicker(color: Int?, onSelect: (Int?) -> Unit) {
    Text(stringResource(R.string.account_color), style = MaterialTheme.typography.titleSmall)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        accents.forEach { (argb, labelId) ->
            val selected = argb == color
            val label = stringResource(labelId)
            Box(
                Modifier.size(48.dp).selectable(selected, role = Role.RadioButton) {
                    onSelect(argb)
                }.semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.size(38.dp), shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    color = argb?.let { Color(it) } ?: MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (argb == null) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.onSurfaceOf(Color(argb)),
                ) {
                    if (selected) Icon(painterResource(R.drawable.ic_account_check), null, Modifier.padding(7.dp))
                }
            }
        }
    }
}
