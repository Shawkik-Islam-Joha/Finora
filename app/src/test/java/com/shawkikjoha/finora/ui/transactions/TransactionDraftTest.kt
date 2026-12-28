package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.domain.*
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class TransactionDraftTest {
    private val now = ZonedDateTime.parse("2026-01-10T00:01:02+06:00[Asia/Dhaka]")
    private val draft = TransactionDraft(
        source = "cash", date = now.toLocalDate(), amount = "১২৩.০৫", category = "food",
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
}
