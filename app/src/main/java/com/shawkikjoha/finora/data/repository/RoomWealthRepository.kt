package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.dao.InvestmentRow
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class RoomWealthRepository(
    private val db: FinoraDatabase,
    private val clock: Clock? = null,
) : WealthRepository {
    private val dao = db.wealth()

    internal suspend fun reservations(): List<Reservation> {
        val rows = dao.reservationRows()
        return rows.groupBy { it.accountId to it.goalId }.values.mapNotNull { changes ->
            val total = changes.sumOf { it.deltaMinor.toBigInteger() }
            require(total.signum() >= 0 && total.bitLength() <= 63)
            val first = changes.first()
            if (total.signum() == 0) null
            else Reservation(first.accountId, first.goalId, first.name, Bdt(total.toLong()))
        }
    }

    // Read one committed state. Release the database before replaying lots and loans.
    override suspend fun summary(): WealthSummary {
        val snapshot = db.withTransaction {
            val localClock = clock ?: Clock.systemDefaultZone()
            val instant = localClock.instant()
            val cutoff = instant.toEpochMilli()
            val day = instant.atZone(localClock.zone).toLocalDate().toEpochDay()
            Portfolio(db.ledger().readSnapshot(), dao.postedMovements(cutoff), dao.latestPrices(cutoff),
                dao.metals(), dao.metalPrices(cutoff), dao.investments(cutoff, day), day,
                dao.loans().filter { it.startDay <= day }, dao.postedRepayments(cutoff))
        }
        return withContext(Dispatchers.Default) { snapshot.summarize() }
    }

    override suspend fun reserved(accountId: String) = dao.allocations(accountId).reservedTotal()

    override suspend fun allocate(command: SavingsAllocation) {
        val localClock = clock ?: Clock.systemDefaultZone()
        val transactions = RoomTransactionRepository(db, localClock)
        db.withTransaction {
            val (id, goal, account, delta, funding) = command
            if (dao.event(id) != null) throw LedgerViolation(LedgerError.DUPLICATE_ID)
            val owner = requireNotNull(dao.goal(goal))
            require(!owner.archived && (delta < Bdt.ZERO || owner.asGoal().status == GoalStatus.ACTIVE))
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
            if (db.goalTotal(goal) < Bdt(owner.targetMinor) && owner.asGoal().status == GoalStatus.COMPLETE) {
                check(dao.updateGoal(owner.copy(status = GoalStatus.ACTIVE.name)) == 1)
            }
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
    checkPrincipal(id, balance)
    val reserved = wealth().allocations(id).reservedTotal()
    if (reserved > Bdt.ZERO && reserved > balance) throw LedgerViolation(LedgerError.RESERVED)
}

private class Portfolio(
    val ledger: LedgerSnapshot,
    val movements: List<AssetMovementEntity>,
    val prices: List<ValuationEntity>,
    val metals: List<MetalEntity>,
    val rates: List<MetalPriceEntity>,
    val investments: List<InvestmentRow>,
    val day: Long,
    val loans: List<LoanEntity>,
    val repayments: List<RepaymentEntity>,
) {
    fun summarize(): WealthSummary {
        val tracked = investments.toInvestments(java.time.LocalDate.ofEpochDay(day)).associateBy { it.id }
        val positions = mutableMapOf<String, Position>()
        for (movement in movements) {
            if (movement.holdingId in tracked) continue
            val before = positions[movement.holdingId] ?: Position(BigDecimal.ZERO, Bdt.ZERO)
            val units = movement.quantity.toBigDecimal()
            val amount = Bdt(movement.amountMinor)
            val fees = Bdt(movement.feesMinor)
            positions[movement.holdingId] = when (movement.action) {
                AssetAction.OPENING, AssetAction.PURCHASE, AssetAction.GIFT -> before.buy(units, amount, fees)
                AssetAction.SALE, AssetAction.LOSS, AssetAction.DAMAGE -> before.sell(units, amount, fees).remaining
            }
        }
        val quotes = prices.associate { it.holdingId to Bdt(it.unitPriceMinor) }
        val details = metals.associateBy { it.holdingId }
        val latest = rates.groupBy { it.metal to it.purity }
        val assets = positions.filterValues { it.units.signum() > 0 }.mapValues { (id, position) ->
            val metal = details[id]
            if (metal == null) quotes[id]?.let(position::value)
            else latest[metal.metal to metal.purity]?.firstOrNull()?.rate()?.value(position.units, resale = true)
        }
        val investmentValues = tracked.filterValues { it.position.units.signum() > 0 }.mapValues { it.value.value }
        val payments = repayments.groupBy { it.loanId }
        val obligations = loans.map { loan ->
            val opening = LoanBalance(loan.id, loan.direction, Bdt(loan.principalMinor))
            payments[loan.id].orEmpty().fold(opening) { balance, payment ->
                balance.repay(Bdt(payment.principalMinor), Bdt(payment.interestMinor), Bdt(payment.feeMinor)).remaining
            }
        }
        return wealthSummary(ledger.summary().total, assets + investmentValues, obligations)
    }
}
