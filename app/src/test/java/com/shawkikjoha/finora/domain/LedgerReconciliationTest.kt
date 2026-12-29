package com.shawkikjoha.finora.domain

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class LedgerReconciliationTest {
    @Test fun twentyThousandMixedPostingsReconcileInAnyOrder() {
        val random = Random(270)
        val accounts = AccountType.entries.mapIndexed { index, type ->
            LedgerAccount("a$index", type, LocalDate.ofEpochDay(0), Bdt(index * 101L - 55), archived = index == 1)
        }
        val balances = accounts.map { it.opening.poisha }.toMutableList()
        val opening = balances.sum()
        var principal = 0L
        var credits = 0L
        var debits = 0L
        val entries = List(20_000) { index ->
            val source = random.nextInt(accounts.size)
            val other = (source + random.nextInt(1, accounts.size)) % accounts.size
            val amount = random.nextLong(1, 100_001)
            val kind = TransactionKind.entries.random(random)
            when (kind) {
                TransactionKind.METAL_SALE, TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN -> {
                    val delta = if (kind == TransactionKind.METAL_SALE || kind == TransactionKind.ASSET_SALE || kind == TransactionKind.LOAN_IN) amount else -amount
                    balances[source] += delta
                    principal += delta
                }
                TransactionKind.INCOME -> {
                    balances[source] += amount
                    credits += amount
                }
                TransactionKind.EXPENSE -> {
                    balances[source] -= amount
                    debits += amount
                }
                TransactionKind.TRANSFER -> {
                    balances[source] -= amount
                    balances[other] += amount
                }
            }
            LedgerEntry(
                "e$index", accounts[source].id, kind, Bdt(amount), index.toLong(),
                destinationAccountId = if (kind == TransactionKind.TRANSFER) accounts[other].id else null,
            )
        }
        val result = LedgerSnapshot(accounts, emptyList(), entries).summary()
        assertEquals(Bdt(credits), result.income)
        assertEquals(Bdt(debits), result.expenses)
        assertEquals(Bdt(opening + credits - debits + principal), result.total)
        assertEquals(result.total, result.available + result.savings + result.archived)
        assertEquals(Bdt(balances[1]), result.archived)
        assertEquals(Bdt(balances[3] + balances[4]), result.savings)
        accounts.forEachIndexed { i, account -> assertEquals(Bdt(balances[i]), result.balances[account.id]) }
        assertEquals(result, LedgerSnapshot(accounts.reversed(), emptyList(), entries.shuffled(random)).summary())
    }

    @Test fun arbitrarySignedPoishaRoundTripWithoutRounding() {
        val random = Random(271)
        repeat(10_000) {
            val amount = Bdt(random.nextLong())
            assertEquals(amount, Bdt.parseOrNull(amount.decimal()))
        }
    }
}
