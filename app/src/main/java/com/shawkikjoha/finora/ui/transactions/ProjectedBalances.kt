package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.AmountLine
import com.shawkikjoha.finora.ui.theme.*
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun ProjectedBalances(data: FinanceOverview, draft: TransactionDraft, original: PostedTransaction?) {
    if ((draft.parsedAmount() ?: Bdt.ZERO) <= Bdt.ZERO) return
    val ledger = remember(data) { lazy { PreviewLedger(data) } }
    // Drop stale projections immediately, including when a transfer becomes incomplete.
    key(ledger, draft.copy(description = ""), original) {
        val result by produceState<Projection?>(null) {
            do {
                val next = withContext(Dispatchers.Default) {
                    ledger.value.preview(draft, original, ZonedDateTime.now())
                }
                value = next
                if (next.error != LedgerError.FUTURE_POSTING) break
                delay(1000)
            } while (true)
        }
        result?.let { preview ->
            if (preview.error != null) {
                Text(stringResource(preview.error.message()), Modifier.testTag("preview-error").semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            } else {
                val surface = MaterialTheme.colorScheme.surfaceContainerLow
                Surface(color = surface, shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.tx_projected), style = MaterialTheme.typography.titleSmall)
                        for ((row, after) in preview.changes) {
                            AmountLine(row.account.name, stringResource(R.string.tx_route, row.balance.displayAmount(), after.displayAmount()),
                                balanceColor(after, surface), Modifier.testTag("projected-" + row.account.id))
                        }
                        if (preview.changes.any { it.after < Bdt.ZERO }) {
                            Text(stringResource(R.string.tx_negative), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                color = LocalFinanceColors.current.warning.onSurfaceOf(surface),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
