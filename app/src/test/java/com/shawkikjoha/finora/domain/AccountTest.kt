package com.shawkikjoha.finora.domain

import com.shawkikjoha.finora.ui.accounts.AccountDraft
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AccountTest {
    private val today = LocalDate.of(2026, 1, 14)
    private val account = Account("a", "  Cash  ", AccountType.CASH, today, notes = "   ")

    private fun rejects(issue: AccountIssue, block: () -> Unit) {
        assertEquals(issue, assertThrows(AccountException::class.java) { block() }.issue)
    }

    @Test
    fun normalizesNamesAndOptionalNotes() {
        val normalized = account.normalized(today)
        assertEquals("Cash", normalized.name)
        assertNull(normalized.notes)
        assertEquals("Personal", account.copy(notes = " Personal ").normalized(today).notes)
    }

    @Test
    fun invalidNamesNotesAndFutureDatesAreRejected() {
        for (name in listOf(" ", "a\nb", "A".repeat(61))) {
            rejects(AccountIssue.NAME) { account.copy(name = name).normalized(today) }
        }
        rejects(AccountIssue.NOTES) { account.copy(notes = "a".repeat(501)).normalized(today) }
        rejects(AccountIssue.FUTURE_DATE) { account.copy(openedOn = today.plusDays(1)).normalized(today) }
    }

    @Test
    fun blankMeansZeroOnlyForNewAccounts() {
        val new = AccountDraft(null, name = "Wallet")
        assertEquals(Bdt.ZERO, new.toAccount().opening)
        assertEquals(new.id, new.copy(amount = "1").toAccount().id)
        assertEquals(Bdt(-10_075), new.copy(amount = "-১০০.৭৫").toAccount().opening)
        rejects(AccountIssue.AMOUNT) { AccountDraft(account, amount = "").toAccount() }
        rejects(AccountIssue.AMOUNT) { new.copy(amount = "12.345").toAccount() }
    }

    @Test
    fun openingAnEditorPreservesTheStoredFields() {
        for (type in AccountType.entries) {
            val existing = account.copy(type = type, opening = Bdt(Long.MIN_VALUE),
                iconKey = "mobile", colorArgb = 0xFF006B58.toInt())
            assertEquals(existing, AccountDraft(existing).toAccount())
        }
    }
}
