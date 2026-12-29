package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.domain.*
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class TransactionDraftTest {
    @Test fun previewHonorsMultipleGoalReservationsToTheLastPoisha() {
        val save = Account("save", "Savings", AccountType.SAVINGS, now.toLocalDate(), Bdt(1800000))
        val summary = LedgerSnapshot(listOf(LedgerAccount(save.id, save.type, save.openedOn, save.opening)),
            emptyList(), emptyList()).summary()
        val accounts = AccountOverview(listOf(AccountBalance(save, save.opening)), summary)
        val preview = PreviewLedger(FinanceOverview(accounts, emptyList(), emptyList(),
            listOf(Reservation("save", "g", "Trip", Bdt(300000)), Reservation("save", "h", "Home", Bdt(500000)))))
        val allowed = draft.copy(source = "save", category = null, amount = "10000")
        assertEquals(Bdt(800000), preview.preview(allowed, null, now).changes.single().after)
        assertEquals(LedgerError.RESERVED, preview.preview(allowed.copy(amount = "10000.01"), null, now).error)
    }
    private val now = ZonedDateTime.parse("2026-01-10T00:01:02+06:00[Asia/Dhaka]")
    private val draft = TransactionDraft(
        source = "cash", anchor = now, amount = "১২৩.০৫", category = "food",
    )

    @Test fun keepsExactPoishaPostingDateAndSubmissionId() {
        val today = draft.entry(now)
        assertEquals(Bdt(12_305), today.amount)
        assertEquals(now.toInstant().toEpochMilli(), today.occurredAtMillis)
        val previous = draft.copy(date = draft.date.minusDays(1)).entry(now)
        assertEquals(today.id, previous.id)
        assertEquals(now.minusDays(1).toInstant().toEpochMilli(), previous.occurredAtMillis)
    }

    @Test fun switchingTypeAndSourceRemovesInvalidSelections() {
        assertEquals(draft, draft.selectKind(TransactionKind.EXPENSE))
        val transfer = draft.selectKind(TransactionKind.TRANSFER).copy(destination = "save")
        assertNull(transfer.category)
        assertNull(transfer.selectSource("save").destination)
        val pay = transfer.selectKind(TransactionKind.INCOME)
        assertNull(pay.destination)
        assertNull(pay.category)
        assertEquals(draft.id, pay.id)
        assertEquals(draft.amount, pay.amount)
    }

    @Test fun rejectsInvalidAmountMissingSourceAndFutureDates() {
        for (value in listOf("", "0", "-1", "1.234", "1,000", "1e3")) {
            val failure = assertThrows(LedgerViolation::class.java) { draft.copy(amount = value).entry(now) }
            assertEquals(LedgerError.NON_POSITIVE_AMOUNT, failure.reason)
        }
        assertEquals(LedgerError.ACCOUNT_MISSING, assertThrows(LedgerViolation::class.java) {
            draft.copy(source = null).entry(now)
        }.reason)
        assertEquals(LedgerError.FUTURE_POSTING, assertThrows(LedgerViolation::class.java) {
            draft.copy(date = draft.date.plusDays(1)).entry(now)
        }.reason)
    }

    @Test fun duplicateEveryKindCopiesInputsAndAllocatesOneNewIdPerDraft() {
        for (kind in TransactionKind.entries) {
            val old = draft.selectKind(kind).copy(
                destination = if (kind == TransactionKind.TRANSFER) "bank" else null,
                category = if (kind == TransactionKind.INCOME) "salary" else if (kind == TransactionKind.EXPENSE) "food" else null,
                date = draft.date.minusDays(4),
            ).entry(now)
            val posted = PostedTransaction(old, "খাবার\nLunch", 1, 2)
            val copy = TransactionDraft.from(posted, true, now)
            assertNotEquals(old.id, copy.id)
            assertNotEquals(copy.id, TransactionDraft.from(posted, true, now).id)
            assertEquals(posted.description, copy.description)
            assertEquals(old.copy(id = copy.id, occurredAtMillis = now.toInstant().toEpochMilli()), copy.entry(now.plusHours(1)))
            assertEquals(copy.id, copy.copy(amount = "৫০").entry(now).id)
        }
    }

    @Test fun editsKeepExactPostingAcrossZonesAndRejectFutureTimesAndSkippedHours() {
        val old = draft.entry(now).copy(occurredAtMillis = now.toInstant().toEpochMilli() - 123)
        val posted = PostedTransaction(old, null, 1, 2)
        val edit = TransactionDraft.from(posted, false, now)
        assertEquals(old, edit.entry(now.withZoneSameInstant(java.time.ZoneOffset.UTC)))
        val earlier = edit.copy(time = java.time.LocalTime.MIDNIGHT)
        assertEquals(now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli(), earlier.entry(now).occurredAtMillis)
        assertEquals(LedgerError.FUTURE_POSTING, assertThrows(LedgerViolation::class.java) {
            edit.copy(time = java.time.LocalTime.NOON).entry(now)
        }.reason)
        val spring = ZonedDateTime.parse("2026-03-08T12:00:00-04:00[America/New_York]")
        assertThrows(LedgerViolation::class.java) {
            draft.copy(anchor = spring, date = spring.toLocalDate(), time = java.time.LocalTime.of(2, 30)).entry(spring)
        }
    }

    private fun ledger(opening: Bdt, vararg history: PostedTransaction): PreviewLedger {
        val cash = Account("cash", "Cash", AccountType.CASH, now.toLocalDate(), opening)
        val accounts = listOf(cash, cash.copy(id = "save", opening = Bdt.ZERO))
        val summary = LedgerSnapshot(accounts.map { LedgerAccount(it.id, it.type, it.openedOn, it.opening) },
            emptyList(), history.map { it.entry }).summary()
        val rows = accounts.map { AccountBalance(it, summary.balances.getValue(it.id)) }
        return PreviewLedger(FinanceOverview(AccountOverview(rows, summary), emptyList(), history.toList()))
    }

    @Test fun previewUsesExactMixedDigitsAndRespondsToNewBalances() {
        val expense = draft.copy(category = null, amount = ".৫0")
        assertEquals(Bdt(50), expense.entry(now).amount)
        assertEquals(Bdt(-50), ledger(Bdt.ZERO).preview(expense, null, now).changes.single().after)
        assertEquals(Bdt(25), ledger(Bdt(75)).preview(expense, null, now).changes.single().after)
        val income = expense.selectKind(TransactionKind.INCOME)
        assertEquals(Bdt(125), ledger(Bdt(75)).preview(income, null, now).changes.single().after)
        assertEquals(LedgerError.OVERFLOW, ledger(Bdt(Long.MAX_VALUE)).preview(income, null, now).error)
    }

    @Test fun reversingTransferOrChangingKindRestoresOldSidesExactlyOnce() {
        val move = draft.selectKind(TransactionKind.TRANSFER).copy(destination = "save")
        val old = PostedTransaction(move.entry(now), null, 1, 2)
        val ledger = ledger(old.entry.amount, old)
        fun preview(edit: TransactionDraft) = ledger.preview(edit, old, now).changes.associate { it.row.account.id to it.after }
        assertEquals(mapOf("cash" to Bdt.ZERO, "save" to old.entry.amount), preview(move))
        val reversed = move.copy(source = "save", destination = "cash", amount = "1")
        assertEquals(mapOf("cash" to Bdt(12405), "save" to Bdt(-100)), preview(reversed))
        assertEquals(mapOf("cash" to Bdt(12305), "save" to Bdt(100)), preview(reversed.selectKind(TransactionKind.INCOME)))
        assertEquals(LedgerError.ENTRY_CHANGED, ledger.preview(move, old.copy(updatedAtMillis = 3), now).error)
    }
}
