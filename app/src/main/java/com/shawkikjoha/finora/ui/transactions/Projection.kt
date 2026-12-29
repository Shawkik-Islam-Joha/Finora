package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.domain.*
import java.time.ZonedDateTime

internal data class BalanceChange(val row: AccountBalance, val after: Bdt)
internal data class Projection(val changes: List<BalanceChange> = emptyList(), val error: LedgerError? = null)

// Use one committed snapshot for both columns. Rebuild only when the observed ledger changes.
internal class PreviewLedger(data: FinanceOverview) {
    private val reserved = data.reservations.groupBy { it.accountId }.mapValues { (_, rows) ->
        rows.sumOf { it.amount.poisha.toBigInteger() }
    }
    private val locked = data.lockedPrincipal
    private val posted = data.history.associateBy { it.entry.id }
    private val ledger = LedgerSnapshot(
        data.accounts.rows.map { row ->
            val a = row.account
            LedgerAccount(a.id, a.type, a.openedOn, a.opening, a.archived)
        },
        data.categories.map { LedgerCategory(it.id, it.kind, it.archived) },
        data.history.map { it.entry },
    )
    private val accounts = data.accounts.rows.associateBy { it.account.id }

    fun preview(draft: TransactionDraft, original: PostedTransaction?, now: ZonedDateTime): Projection {
        return try {
            if (original != null && posted[original.entry.id] != original) throw LedgerViolation(LedgerError.ENTRY_CHANGED)
            val old = original?.entry
            val entry = draft.entry(now, old?.occurredAtMillis)
            val result = if (old == null) ledger.previewNew(entry, now.zone) else ledger.previewEdit(entry, now.zone)
            val ids = listOfNotNull(entry.accountId, entry.destinationAccountId, old?.accountId, old?.destinationAccountId)
            for (id in ids) {
                val held = reserved[id] ?: locked[id]?.poisha?.toBigInteger() ?: continue
                if (result.balances.getValue(id).poisha.toBigInteger() < held) throw LedgerViolation(LedgerError.RESERVED)
            }
            Projection(ids.distinct().map { BalanceChange(accounts.getValue(it), result.balances.getValue(it)) })
        } catch (failure: LedgerViolation) {
            Projection(error = failure.reason)
        } catch (_: ArithmeticException) {
            Projection(error = LedgerError.OVERFLOW)
        }
    }
}
