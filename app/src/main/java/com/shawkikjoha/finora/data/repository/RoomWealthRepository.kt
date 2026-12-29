package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.math.BigInteger
import java.time.Clock

class RoomWealthRepository(
    private val db: FinoraDatabase,
    private val clock: Clock? = null,
) : WealthRepository {
    private val dao = db.wealth()

    override suspend fun reserved(accountId: String) = dao.allocations(accountId).reservedTotal()

    override suspend fun allocate(command: SavingsAllocation) {
        val localClock = clock ?: Clock.systemDefaultZone()
        val transactions = RoomTransactionRepository(db, localClock)
        db.withTransaction {
            val (id, goal, account, delta, funding) = command
            if (dao.event(id) != null) throw LedgerViolation(LedgerError.DUPLICATE_ID)
            require(dao.goal(goal)?.archived == false) { "Select an active goal" }
            val target = db.accounts().find(account) ?: throw LedgerViolation(LedgerError.ACCOUNT_MISSING)
            require(target.type == AccountType.SAVINGS && !target.isArchived && !dao.hasPlan(account))
            val now = localClock.millis()
            dao.addEvent(WealthEventEntity(id, WealthKind.ALLOCATION, now))
            val transfer = when (funding) {
                Funding.OnHand -> null
                is Funding.Transfer -> transactions.create(
                    LedgerEntry(id, funding.from, TransactionKind.TRANSFER, delta, now, account)
                )
                is Funding.Existing -> {
                    val original = funding.original
                    if (transactions.find(original.entry.id) != original) throw LedgerViolation(LedgerError.ENTRY_CHANGED)
                    require(original.entry.kind == TransactionKind.TRANSFER &&
                        original.entry.destinationAccountId == account && original.entry.amount == delta)
                    original
                }
            }
            if (transfer != null) {
                val transactionId = transfer.entry.id
                if (dao.linked(transactionId)) throw LedgerViolation(LedgerError.LINKED)
                dao.link(WealthLinkEntity(transactionId, id, LinkRole.TRANSFER))
            }
            dao.allocate(AllocationEntity(id, goal, account, delta.poisha))
            // Re-read inside this transaction, including any new transfer and every other goal.
            val balance = db.ledger().readSnapshot().summary().balances.getValue(account)
            db.checkReservation(account, balance)
        }
    }
}

private fun List<AllocationEntity>.reservedTotal(): Bdt {
    val total = groupBy { it.goalId }.values.fold(BigInteger.ZERO) { sum, changes ->
        val amount = changes.fold(BigInteger.ZERO) { value, row -> value + row.deltaMinor.toBigInteger() }
        if (amount.signum() < 0) throw LedgerViolation(LedgerError.RESERVED)
        sum + amount
    }
    if (total.bitLength() > 63) throw LedgerViolation(LedgerError.OVERFLOW)
    return Bdt(total.toLong())
}

/** Must run under the caller's write transaction. Existing unallocated overdrafts stay valid. */
internal suspend fun FinoraDatabase.checkReservation(id: String, balance: Bdt) {
    val reserved = wealth().allocations(id).reservedTotal()
    if (reserved > Bdt.ZERO && reserved > balance) throw LedgerViolation(LedgerError.RESERVED)
}
