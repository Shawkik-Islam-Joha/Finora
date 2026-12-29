package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.dao.InvestmentRow
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.*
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
            portfolio(db.ledger().readSnapshot(), cutoff, day)
        }
        return withContext(Dispatchers.Default) { snapshot.summarize().summary }
    }

    private suspend fun portfolio(ledger: LedgerSnapshot, cutoff: Long, day: Long) =
        Portfolio(ledger, dao.nonInvestmentMovements(cutoff), dao.latestPrices(cutoff),
            dao.metals(), dao.metalPrices(cutoff), dao.investments(cutoff, day), day,
            dao.loans().filter { it.startDay <= day }, dao.postedRepayments(cutoff))

    internal fun observeDashboard(date: LocalDate?, history: Boolean) =
        db.invalidationTracker.createFlow(
            "accounts", "transactions", "categories", "wealth_events", "wealth_links", "holdings",
            "asset_movements", "valuations", "investment_entries", "metal_details", "metal_prices",
            "loans", "repayments", "loan_terms", "loan_dues", "loan_receipts", "counterparties",
            "deposit_terms", "deposit_actions", "deposit_plans", "deposit_payments",
            "deposit_installments", "goals", "goal_allocations"
        ).conflate().map { dashboard(date, history) }.flowOn(Dispatchers.Default)

    internal suspend fun dashboard(date: LocalDate? = null, history: Boolean = true): WealthDashboardData =
        withContext(Dispatchers.Default) {
            val local = clock ?: Clock.systemDefaultZone()
            val instant = local.instant()
            val today = instant.atZone(local.zone).toLocalDate()
            val end = date ?: today
            require(end <= today)
            val current = end == today
            val days = if (history) (5L downTo 1L).map {
                YearMonth.from(end).minusMonths(it).atEndOfMonth()
            } + end else listOf(end)

            // All dates share one read transaction. Replay each position after releasing Room.
            val build = db.withTransaction {
                val accounts = db.ledger().accounts()
                val categories = db.ledger().categories()
                val entries = db.ledger().entries()
                val names = dao.holdings().associate { it.id to it.name }
                val holds = if (current) reservations() else emptyList()
                val goals = if (current) dao.goals().filterNot { it.archived } else emptyList()
                val deposits = if (current) RoomDepositRepository(db, local).records() else emptyList()
                val debts = if (current) RoomDebtRepository(db, local).records() else emptyList()
                val snapshots = days.map { day ->
                    val cutoff = if (day == today) instant.toEpochMilli()
                        else day.plusDays(1).atStartOfDay(local.zone).toInstant().toEpochMilli() - 1
                    val opened = accounts.filter { it.openedOn <= day }
                    val ids = opened.mapTo(hashSetOf()) { it.id }
                    val posted = entries.filter {
                        it.occurredAtMillis <= cutoff && it.accountId in ids &&
                            (it.destinationAccountId == null || it.destinationAccountId in ids)
                    }
                    portfolio(LedgerSnapshot(opened, categories, posted), cutoff, day.toEpochDay())
                }
                fun calculate(): WealthDashboardData {
                    val points = snapshots.map { it.summarize(local.zone) }
                    val point = points.last()
                    val active = accounts.filter { !it.archived && it.id in point.ledger.balances }
                    val locked = active.filter { it.type == AccountType.DEPOSIT }
                        .sumOf { point.ledger.balances.getValue(it.id).poisha.toBigInteger() }
                    val saving = active.filter { it.type in setOf(AccountType.DEPOSIT, AccountType.SAVINGS) }
                        .mapTo(hashSetOf()) { it.id }
                    val start = end.withDayOfMonth(1).atStartOfDay(local.zone).toInstant().toEpochMilli()
                    val net = if (!current) BigInteger.ZERO else entries.filter {
                        it.occurredAtMillis in start..instant.toEpochMilli() &&
                            (it.accountId in saving) != (it.destinationAccountId in saving)
                    }.sumOf { it.savingsChange(it.destinationAccountId in saving) }
                    val byGoal = holds.groupBy { it.goalId }
                    return WealthDashboardData(point, points.dropLast(1),
                        point.summary.missingPrices.map { names[it] ?: it },
                        point.staleMetalIds.map { names[it] ?: it }, locked, net,
                        holds.filter { it.accountId in saving }.sumOf { it.amount.poisha.toBigInteger() },
                        goals.map { goal ->
                            GoalProgress(goal.name, byGoal[goal.id].orEmpty().sumOf { it.amount.poisha.toBigInteger() },
                                Bdt(goal.targetMinor))
                        }, agenda(deposits, debts))
                }
                ::calculate
            }
            build()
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
    fun summarize(zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): WealthPoint {
        val date = LocalDate.ofEpochDay(day)
        val threshold = date.minusDays(30).atStartOfDay(zone).toInstant().toEpochMilli()
        val stale = mutableListOf<String>()
        val tracked = investments.toInvestments(java.time.LocalDate.ofEpochDay(day))
        var realized = tracked.sumOf { it.realized.poisha.toBigInteger() }
        val positions = mutableMapOf<String, Position>()
        for (movement in movements) {
            val before = positions[movement.holdingId] ?: Position(BigDecimal.ZERO, Bdt.ZERO)
            val units = movement.quantity.toBigDecimal()
            val amount = Bdt(movement.amountMinor)
            val fees = Bdt(movement.feesMinor)
            positions[movement.holdingId] = when (movement.action) {
                AssetAction.OPENING, AssetAction.PURCHASE, AssetAction.GIFT -> before.buy(units, amount, fees)
                AssetAction.SALE, AssetAction.LOSS, AssetAction.DAMAGE -> before.sell(units, amount, fees).also {
                    realized += it.realizedGain.poisha.toBigInteger()
                }.remaining
            }
        }
        val quotes = prices.associate { it.holdingId to Bdt(it.unitPriceMinor) }
        val details = metals.associateBy { it.holdingId }
        val latest = rates.groupBy { it.metal to it.purity }
        val assets = positions.filterValues { it.units.signum() > 0 }.mapValues { (id, position) ->
            val metal = details[id]
            if (metal == null) quotes[id]?.let(position::value)
            else latest[metal.metal to metal.purity]?.firstOrNull()?.let {
                if (it.asOfMillis < threshold) stale.add(id)
                it.rate().value(position.units, resale = true)
            }
        }
        val investmentValues = tracked.filter { it.position.units.signum() > 0 }.associate { it.id to it.value }
        val payments = repayments.groupBy { it.loanId }
        val obligations = loans.map { loan ->
            val opening = LoanBalance(loan.id, loan.direction, Bdt(loan.principalMinor))
            payments[loan.id].orEmpty().fold(opening) { balance, payment ->
                balance.repay(Bdt(payment.principalMinor), Bdt(payment.interestMinor), Bdt(payment.feeMinor)).remaining
            }
        }
        val balances = ledger.summary()
        val summary = wealthSummary(balances.total, assets + investmentValues, obligations)
        val basis = positions.values.sumOf { it.basis.poisha.toBigInteger() } +
            tracked.sumOf { it.position.basis.poisha.toBigInteger() }
        return WealthPoint(LocalDate.ofEpochDay(day), summary, balances,
            assets.filterKeys { it in details }.values.filterNotNull().sumOf { it.poisha.toBigInteger() },
            realized, if (summary.missingPrices.isEmpty()) summary.pricedAssets.poisha.toBigInteger() - basis else null,
            tracked.sumOf { it.dividends.poisha.toBigInteger() }, stale)
    }
}
