package com.shawkikjoha.finora.ui.components

import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.ui.theme.balanceColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

// Measure both texts at their natural width. If they cannot share a line,
// the amount gets a full line of its own, including at large font scales.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AmountLine(
    label: String,
    amount: String,
    ink: Color,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    val type = MaterialTheme.typography
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, Modifier.padding(end = 8.dp), style = if (emphasized) type.titleMedium else type.bodyMedium)
        MoneyText(amount, ink, if (emphasized) type.titleMedium else type.titleSmall, modifier)
    }
}

@Composable
internal fun MoneyText(value: String, ink: Color, style: TextStyle, modifier: Modifier = Modifier) {
    Text(value, modifier, color = ink, style = style.copy(fontFeatureSettings = "tnum"))
}

@Composable
internal fun BalanceLine(label: Int, amount: Bdt, tag: String, role: Color = LocalContentColor.current, masked: Boolean = false) {
    AmountLine(stringResource(label), if (masked) stringResource(R.string.home_hidden) else amount.displayAmount(),
        if (masked) LocalContentColor.current else balanceColor(amount, MaterialTheme.colorScheme.primaryContainer, role),
        Modifier.testTag(tag))
}

@Composable
internal fun BalancePanel(label: Int, amount: Bdt, tag: String, masked: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val surface = MaterialTheme.colorScheme.primaryContainer
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = surface)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
            MoneyText(if (masked) stringResource(R.string.home_hidden) else amount.displayAmount(),
                if (masked) LocalContentColor.current else balanceColor(amount, surface), MaterialTheme.typography.headlineLarge,
                Modifier.testTag(tag))
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = LocalContentColor.current.copy(alpha = .2f))
            content()
        }
    }
}

// Leave scrollable end padding for the action without shrinking the viewport.
@Composable
internal fun ActionList(
    label: Int,
    tag: String,
    showAdd: Boolean,
    add: () -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (androidx.compose.ui.unit.Dp) -> Unit,
) {
    var compact by remember { mutableStateOf(false) }
    val scroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y != 0f) compact = consumed.y < 0f
                return Offset.Zero
            }
        }
    }
    val density = LocalDensity.current
    var height by remember { mutableIntStateOf(0) }
    val space = if (showAdd) maxOf(56.dp, with(density) { height.toDp() }) + 24.dp else 0.dp
    Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
        content(space)
        if (showAdd) {
            val title = stringResource(label)
            ExtendedFloatingActionButton(
                onClick = add,
                expanded = !compact && density.fontScale <= 1.5f,
                icon = { Icon(painterResource(R.drawable.ic_account_plus), null) },
                text = { Text(title) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                    .onSizeChanged { height = it.height }.semantics { contentDescription = title }.testTag(tag),
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = space))
    }
}

@Composable
internal fun EmptyPanel(icon: Int, title: Int, detail: Int? = null) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                if (detail != null) Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun DiscardDialog(discard: () -> Unit, keep: () -> Unit) {
    AlertDialog(
        onDismissRequest = keep,
        title = { Text(stringResource(R.string.discard_title)) },
        confirmButton = {
            TextButton(onClick = discard) {
                Text(stringResource(R.string.discard), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = keep) { Text(stringResource(R.string.keep_editing)) } },
    )
}

@Composable
internal fun rememberSaveFeedback(messages: Flow<Int>): SnackbarHostState {
    val host = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(messages, resources) {
        messages.collectLatest { host.showSnackbar(resources.getString(it)) }
    }
    return host
}
