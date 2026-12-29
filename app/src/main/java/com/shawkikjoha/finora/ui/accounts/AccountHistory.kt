package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.domain.*
import java.math.BigInteger

internal enum class AccountOrder { NAME, HIGH, LOW }

internal data class AccountOptions(
    val order: AccountOrder = AccountOrder.NAME,
    val group: Boolean = false,
    val hideZero: Boolean = false,
) {
    fun rows(accounts: List<AccountBalance>, archived: Boolean): List<AccountBalance> {
        val byName = compareBy<AccountBalance, String>(String.CASE_INSENSITIVE_ORDER) { it.account.name }
            .thenBy { it.account.id }
        val orderBy = when (order) {
            AccountOrder.NAME -> byName
            AccountOrder.HIGH -> compareByDescending<AccountBalance> { it.balance }.then(byName)
            AccountOrder.LOW -> compareBy<AccountBalance> { it.balance }.then(byName)
        }
        val comparator = if (group) compareBy<AccountBalance> { it.account.type }.then(orderBy) else orderBy
        return accounts.filter { it.account.archived == archived && (!hideZero || it.balance != Bdt.ZERO) }
            .sortedWith(comparator)
    }
}

/** Compute from the same committed overview as the account balance, before any display filters.
 * Repository history is newest first with descending IDs breaking ties. Traverse in reverse to
 * keep a deterministic post-entry balance. Intermediate balances and turnover may exceed Long.
 */
internal class AccountHistory(data: FinanceOverview, val row: AccountBalance) {
    val account = row.account
    val scoped = data.copy(history = data.history.filter {
        it.entry.accountId == account.id || it.entry.destinationAccountId == account.id
    })
    val income: Bdt
    val expenses: Bdt
    val incoming: BigInteger
    val outgoing: BigInteger
    val balances: Map<String, BigInteger>

    init {
        var earned = Bdt.ZERO
        var spent = Bdt.ZERO
        var received = BigInteger.ZERO
        var sent = BigInteger.ZERO
        var balance = account.opening.poisha.toBigInteger()
        val running = mutableMapOf<String, BigInteger>()
        for (posted in scoped.history.asReversed()) {
            val entry = posted.entry
            val value = entry.amount.poisha.toBigInteger()
            when (entry.kind) {
                TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT -> balance -= value
                TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN -> balance += value
                TransactionKind.INCOME -> {
                    earned += entry.amount
                    balance += value
                }
                TransactionKind.EXPENSE -> {
                    spent += entry.amount
                    balance -= value
                }
                TransactionKind.TRANSFER -> if (entry.destinationAccountId == account.id) {
                    received += value
                    balance += value
                } else {
                    sent += value
                    balance -= value
                }
            }
            running[entry.id] = balance
        }
        income = earned
        expenses = spent
        incoming = received
        outgoing = sent
        balances = running
    }
}
