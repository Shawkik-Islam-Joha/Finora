package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.domain.*
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class TransactionDraftTest {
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

    @Test fun debitWarningRemovesOriginalPostingIncludingReversedTransfer() {
        val move = draft.selectKind(TransactionKind.TRANSFER).copy(destination = "save")
        val old = move.entry(now)
        assertFalse(move.overdraws(Bdt.ZERO, old.amount, old))
        assertTrue(move.overdraws(Bdt.ZERO, old.amount + Bdt(1), old))
        assertTrue(move.selectSource("save").overdraws(old.amount, old.amount, old))
        assertFalse(move.overdraws(Bdt(Long.MAX_VALUE), old.amount, old))
    }
}
