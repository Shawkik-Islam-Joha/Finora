package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.transactions.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AccountHistoryTest {
    private val cash = Account("cash", "Cash", AccountType.CASH, LocalDate.of(2020, 1, 1), Bdt(10000))
    private val bank = cash.copy(id = "bank", name = "Bank", type = AccountType.BANK, opening = Bdt.ZERO)
    private val old = cash.copy(id = "old", name = "Old", archived = true)
    private val rows = listOf(AccountBalance(cash, Bdt(8000)), AccountBalance(bank, Bdt(2500)),
        AccountBalance(old, Bdt(8000)))

    private fun post(id: String, kind: TransactionKind, amount: Long, source: String = "cash", dest: String? = null) =
        PostedTransaction(LedgerEntry(id, source, kind, Bdt(amount), 1600000000000, dest), null, 2L, 2L)

    // Equal times exercise the ID tiebreaker. The repository returns descending IDs.
    private val history = listOf(
        post("e", TransactionKind.EXPENSE, 1000, "old"),
        post("d", TransactionKind.TRANSFER, 1000, "old", "cash"),
        post("c", TransactionKind.TRANSFER, 2500, "cash", "bank"),
        post("b", TransactionKind.EXPENSE, 1500),
        post("a", TransactionKind.INCOME, 1000),
    )
    private val summary = LedgerSnapshot(rows.map {
        LedgerAccount(it.account.id, it.account.type, cash.openedOn, it.account.opening, it.account.archived)
    }, emptyList(), history.map { it.entry }).summary()
    private val data = FinanceOverview(AccountOverview(rows, summary), emptyList(), history)

    @Test fun metalPrincipalChangesRunningBalanceOnly() {
        val entries = listOf(post("b", TransactionKind.METAL_SALE, 500), post("a", TransactionKind.METAL_BUY, 2500))
        val statement = AccountHistory(data.copy(history = entries), rows.first())
        assertEquals(7500.toBigInteger(), statement.balances["a"])
        assertEquals(8000.toBigInteger(), statement.balances["b"])
        assertEquals(Bdt.ZERO, statement.income)
        assertEquals(Bdt.ZERO, statement.expenses)
        assertEquals(0.toBigInteger(), statement.outgoing + statement.incoming)
        val totals = ActivityTotals()
        entries.forEach { totals.add(it.entry) }
        assertEquals(Bdt.ZERO, totals.net)
        assertEquals(0.toBigInteger(), totals.transfers)
    }

    @Test fun accountStatementReconcilesInBothDirectionsIncludingArchivedAccounts() {
        for (row in rows) {
            val result = AccountHistory(data, row)
            assertEquals(row.balance, summary.balances.getValue(row.account.id))
            assertEquals(row.balance.poisha.toBigInteger(), result.balances.getValue(result.scoped.history.first().entry.id))
        }
        val result = AccountHistory(data, rows.first())
        assertEquals(listOf("d", "c", "b", "a"), result.scoped.history.map { it.entry.id })
        assertEquals(Bdt(1000), result.income)
        assertEquals(Bdt(1500), result.expenses)
        assertEquals(2500.toBigInteger(), result.outgoing)
        assertEquals(1000.toBigInteger(), result.incoming)
        assertEquals(result.outgoing, AccountHistory(data, rows[1]).incoming)
        assertEquals(result.incoming, AccountHistory(data, rows.last()).outgoing)
    }

    @Test fun filteredHistoryKeepsTheOriginalRunningBalancesAndScope() {
        val account = AccountHistory(data, rows.first())
        val index = ActivityIndex(account.scoped, ActivityCalendar())
        val moves = index.run(ActivityQuery(filters = ActivityFilters(kind = TransactionKind.TRANSFER),
            sort = ActivitySort.OLDEST))
        assertEquals(listOf(7000L, 8000L), moves.rows.map { account.balances.getValue(it.entry.id).toLong() })
        assertEquals(listOf("d"), index.run(ActivityQuery("old")).rows.map { it.entry.id })
        assertEquals(4, index.run(ActivityQuery()).rows.size)
        assertEquals(5, data.history.size)
    }

    @Test fun wideIntermediateBalancesAndRepeatedTransfersAreExact() {
        val limit = Long.MAX_VALUE
        val entries = listOf("d", "c", "b", "a").map { id ->
            if (id == "d" || id == "b") post(id, TransactionKind.TRANSFER, limit, "cash", "bank")
            else post(id, TransactionKind.TRANSFER, limit, "bank", "cash")
        }
        val result = AccountHistory(data.copy(history = entries), AccountBalance(cash, cash.opening))
        assertEquals(limit.toBigInteger() * 2.toBigInteger(), result.incoming)
        assertEquals(result.incoming, result.outgoing)
        assertEquals(limit.toBigInteger() + 10000.toBigInteger(), result.balances["a"])
        assertEquals(10000.toBigInteger(), result.balances["d"])
    }

    @Test fun accountOrganizationHidesOnlyZerosAndSortsWithinGroups() {
        val debt = AccountBalance(cash.copy(id = "debt", name = "Credit"), Bdt(-1))
        val zero = AccountBalance(bank.copy(id = "zero", name = "Other bank"), Bdt.ZERO)
        val list = rows + listOf(debt, zero)
        fun ids(o: AccountOptions, archived: Boolean = false) = o.rows(list, archived).map { it.account.id }
        assertEquals(listOf("bank", "cash", "debt", "zero"), ids(AccountOptions()))
        assertEquals(listOf("cash", "bank", "zero", "debt"), ids(AccountOptions(AccountOrder.HIGH)))
        assertEquals(listOf("debt", "bank", "cash"), ids(AccountOptions(AccountOrder.LOW, hideZero = true)))
        assertEquals(listOf("cash", "debt", "bank", "zero"), ids(AccountOptions(group = true)))
        assertEquals(listOf("old"), ids(AccountOptions(), true))
        assertEquals(5, list.size)
    }
}
