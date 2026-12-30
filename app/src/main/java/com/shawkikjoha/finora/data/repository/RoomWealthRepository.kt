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
    internal val insightBudgets by lazy { RoomBudgetRepository(db) }

    internal fun charts(start: LocalDate, end: LocalDate, zone: java.time.ZoneId): Flow<InsightSeries> {
        fun millis(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
        return combine(db.budgets().cashFlow(millis(start), millis(end.plusDays(1))),
            db.categories().observe(includeArchived = true)) { rows, categories ->
            InsightSeries.build(end, zone, rows, categories.associate { it.id to it.name }, start)
        }.flowOn(Dispatchers.Default)
    }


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
            db.ledger().readSnapshot() to portfolio(cutoff, day)
        }
        return withContext(Dispatchers.Default) { snapshot.second.summarize(snapshot.first.summary()).summary }
    }

    private suspend fun portfolio(cutoff: Long, day: Long) =
        Portfolio(dao.nonInvestmentMovements(cutoff), dao.latestPrices(cutoff),
            dao.metals(), dao.metalPrices(cutoff), dao.investments(cutoff, day), day,
            dao.loans().filter { it.startDay <= day }, dao.postedRepayments(cutoff))

    private fun changes() =
        db.invalidationTracker.createFlow(
            "accounts", "transactions", "categories", "wealth_events", "wealth_links", "holdings",
            "asset_movements", "valuations", "investment_entries", "metal_details", "metal_prices",
            "loans", "repayments", "loan_terms", "loan_dues", "loan_receipts", "counterparties",
            "deposit_terms", "deposit_actions", "deposit_plans", "deposit_payments",
            "deposit_installments", "goals", "goal_allocations"
        ).conflate()

    internal fun observeDashboard(date: LocalDate?, history: Boolean, start: LocalDate? = null) =
        changes().map { dashboard(date, history, start) }.flowOn(Dispatchers.Default)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal fun observeAnalytics(comparison: Comparison) = changes().mapLatest {
        analytics(comparison)
    }.flowOn(Dispatchers.Default)

    internal suspend fun analytics(comparison: Comparison): FinancialReport = withContext(Dispatchers.Default) {
        val local = clock ?: Clock.systemDefaultZone()
        val instant = local.instant()
        val today = instant.atZone(local.zone).toLocalDate()
        val periods = listOf(comparison.previous, comparison.selected)
        val days = periods.flatMap { listOf(it.start.minusDays(1), it.endExclusive.minusDays(1)) }.distinct().sorted()
        require(days.last() <= today)
        val cutoffs = days.map {
            if (it == today) instant.toEpochMilli()
            else it.plusDays(1).atStartOfDay(local.zone).toInstant().toEpochMilli() - 1
        }

        // Capture both ranges together. Aggregation and portfolio replay run outside Room.
        val build = db.withTransaction {
            val accounts = db.ledger().accounts()
            val categories = db.ledger().categories()
            val names = db.accounts().all().associate { it.id to it.name }
            val labels = db.categories().all().associate { it.id to it.name }
            val raw = db.transactions().analyticsEntries()
            val snapshots = days.mapIndexed { i, day -> portfolio(cutoffs[i], day.toEpochDay()) }
            val goals = dao.goals()
            val changes = dao.contributions().groupBy { it.goalId }
            val dps = db.deposits().plans().filter { it.type == DepositType.DPS }.mapTo(hashSetOf()) { it.id }
            val actions = db.deposits().actions().filter {
                it.planId in dps && !it.reversed && (it.action == "PAY" || it.action == "LINK")
            }
            val loans = dao.loans().associateBy { it.id }
            val receipts = db.debts().receipts().associateBy { it.eventId }
            val payments = dao.postedRepayments(instant.toEpochMilli())
            val dates = db.debts().events().associate { it.id to it.occurredAtMillis }
            fun calculate(): FinancialReport {
                val posted = raw.map { it.toModel() }
                val history = LedgerSnapshot(accounts, categories, posted.map { it.entry }).history(days, cutoffs)
                val balances = days.zip(history).toMap()
                val points = days.indices.associate { i -> days[i] to snapshots[i].summarize(history[i], local.zone) }
                val savings = accounts.filter { !it.archived && it.type in setOf(AccountType.SAVINGS, AccountType.DEPOSIT) }
                    .mapTo(hashSetOf()) { it.id }
                fun analyze(period: ReportPeriod): FinancialPeriod {
                    val lines = mutableListOf<FundsLine>()
                    val incoming = mutableListOf<AnalysisEntry>()
                    val outgoing = mutableListOf<AnalysisEntry>()
                    var netSaved = BigInteger.ZERO
                    for (row in posted) {
                        val e = row.entry
                        val day = e.occurredAtMillis.localDay(local.zone)
                        if (!period.containsDate(day) || e.occurredAtMillis > instant.toEpochMilli()) continue
                        val item = AnalysisEntry(row, day, names.getValue(e.accountId),
                            labels[e.categoryId] ?: "Uncategorized")
                        lines.add(FundsLine(item, e.destinationAccountId?.let(names::getValue)))
                        val destination = e.destinationAccountId in savings
                        if ((e.accountId in savings) != destination) netSaved += e.savingsChange(destination)
                        val bucket = when (e.kind) {
                            TransactionKind.INCOME -> incoming
                            TransactionKind.EXPENSE -> outgoing
                            else -> continue
                        }
                        bucket.add(item)
                    }
                    val progress = goals.mapNotNull { goal ->
                        var before = BigInteger.ZERO
                        var after = BigInteger.ZERO
                        for (change in changes[goal.id].orEmpty()) {
                            val day = change.occurredAtMillis.localDay(local.zone)
                            if (day < period.start) before += change.deltaMinor.toBigInteger()
                            if (day < period.endExclusive) after += change.deltaMinor.toBigInteger()
                        }
                        if (before.signum() == 0 && after.signum() == 0) null
                        else GoalTrend(goal.name, before, after, Bdt(goal.targetMinor))
                    }
                    fun paid(direction: LoanDirection, costs: Boolean = false) = payments.sumOf { payment ->
                        val receipt = receipts[payment.eventId]
                        val day = receipt?.let { LocalDate.ofEpochDay(it.day) }
                            ?: dates[payment.eventId]?.localDay(local.zone)
                        if (day != null && period.containsDate(day) && receipt?.writeOff != true &&
                            loans[payment.loanId]?.direction == direction) {
                            payment.principalMinor.toBigInteger() + if (costs)
                                payment.interestMinor.toBigInteger() + payment.feeMinor.toBigInteger()
                            else BigInteger.ZERO
                        }
                        else BigInteger.ZERO
                    }
                    return FinancialPeriod(period, FlowAnalysis(incoming, period), FlowAnalysis(outgoing, period),
                        points.getValue(period.start.minusDays(1)), points.getValue(period.endExclusive.minusDays(1)),
                        netSaved, actions.filter { period.containsDate(LocalDate.ofEpochDay(it.day)) }
                            .sumOf { it.amount.toBigInteger() },
                        paid(LoanDirection.BORROWED), paid(LoanDirection.LENT), progress,
                        StatementBook(accounts, names, period, balances.getValue(period.start.minusDays(1)),
                            balances.getValue(period.endExclusive.minusDays(1)), lines),
                        paid(LoanDirection.BORROWED, costs = true))
                }
                return FinancialReport(analyze(comparison.selected), analyze(comparison.previous))
            }
            ::calculate
        }
        build()
    }

    internal suspend fun dashboard(date: LocalDate? = null, history: Boolean = true, rangeStart: LocalDate? = null): WealthDashboardData =
        withContext(Dispatchers.Default) {
            val local = clock ?: Clock.systemDefaultZone()
            val instant = local.instant()
            val today = instant.atZone(local.zone).toLocalDate()
            val end = date ?: today
            require(end <= today)
            val current = end == today
            val days = if (history && rangeStart != null) insightDates(rangeStart, end, 7)
            else if (history) (5L downTo 1L).map {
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
                val cutoffs = days.map { day ->
                    if (day == today) instant.toEpochMilli()
                    else day.plusDays(1).atStartOfDay(local.zone).toInstant().toEpochMilli() - 1
                }
                val snapshots = days.mapIndexed { i, day -> portfolio(cutoffs[i], day.toEpochDay()) }
                fun calculate(): WealthDashboardData {
                    val ledger = LedgerSnapshot(accounts, categories, entries).history(days, cutoffs)
                    val points = snapshots.mapIndexed { i, snapshot -> snapshot.summarize(ledger[i], local.zone) }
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
                            GoalProgress(goal.id, goal.name, byGoal[goal.id].orEmpty().sumOf { it.amount.poisha.toBigInteger() },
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
    val movements: List<AssetMovementEntity>,
    val prices: List<ValuationEntity>,
    val metals: List<MetalEntity>,
    val rates: List<MetalPriceEntity>,
    val investments: List<InvestmentRow>,
    val day: Long,
    val loans: List<LoanEntity>,
    val repayments: List<RepaymentEntity>,
) {
    fun summarize(balances: LedgerSummary, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): WealthPoint {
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
        val summary = wealthSummary(balances.total, assets + investmentValues, obligations)
        val basis = positions.values.sumOf { it.basis.poisha.toBigInteger() } +
            tracked.sumOf { it.position.basis.poisha.toBigInteger() }
        return WealthPoint(LocalDate.ofEpochDay(day), summary, balances,
            assets.filterKeys { it in details }.values.filterNotNull().sumOf { it.poisha.toBigInteger() },
            realized, if (summary.missingPrices.isEmpty()) summary.pricedAssets.poisha.toBigInteger() - basis else null,
            tracked.sumOf { it.dividends.poisha.toBigInteger() }, stale)
    }
}
