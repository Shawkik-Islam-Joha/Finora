package com.shawkikjoha.finora.data.local

import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import com.shawkikjoha.finora.data.local.entity.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TransactionEntityTest {
    private val expense = TransactionEntity(
        id = "entry", accountId = "cash", kind = TransactionKind.EXPENSE,
        amountMinor = 1L, occurredAtMillis = 0L, createdAtMillis = 1L,
    )

    @Test
    fun amountsMustBePositiveWithoutConvertingToFloatingPoint() {
        for (invalid in listOf(0L, -1L, Long.MIN_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { expense.copy(amountMinor = invalid) }
        }
        assertEquals(Long.MAX_VALUE, expense.copy(amountMinor = Long.MAX_VALUE).amountMinor)
    }

    @Test
    fun aTransferRequiresTwoDistinctAccountsAndNoCategory() {
        val transfer = expense.copy(kind = TransactionKind.TRANSFER, destinationAccountId = "bank")
        for (invalid in listOf(null, "", "  ", transfer.accountId)) {
            assertThrows(IllegalArgumentException::class.java) {
                transfer.copy(destinationAccountId = invalid)
            }
        }
        assertThrows(IllegalArgumentException::class.java) { transfer.copy(categoryId = "food") }
    }

    @Test
    fun incomeAndExpensesCannotSpecifyAnotherAccount() {
        for (kind in listOf(TransactionKind.INCOME, TransactionKind.EXPENSE)) {
            assertThrows(IllegalArgumentException::class.java) {
                expense.copy(kind = kind, destinationAccountId = "bank")
            }
        }
    }
}
