package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.DepositOperation.*
import java.time.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

internal suspend fun FinoraDatabase.principalHeld(account: String): Bdt =
    deposits().activeActions(account).fold(Bdt.ZERO) { sum, row ->
        when (DepositOperation.valueOf(row.action)) {
            PAY, IMPORT, LINK, ROLLOVER -> sum + Bdt(row.amount)
            INTEREST -> sum
            else -> sum - Bdt(row.amount)
        }
    }

internal suspend fun FinoraDatabase.checkPrincipal(account: String, balance: Bdt) {
    val held = principalHeld(account)
    if (held > Bdt.ZERO && balance < held) throw LedgerViolation(LedgerError.RESERVED)
}

class RoomDepositRepository(private val db: FinoraDatabase, private val clock: Clock = Clock.systemDefaultZone()) : DepositRepository {
    private val dao = db.deposits()
    private val wealth = db.wealth()
    private val ledger = RoomTransactionRepository(db, clock)
    override fun observeOverview() = db.invalidationTracker.createFlow("accounts", "deposit_terms",
        "deposit_plans", "deposit_actions", "deposit_installments", "deposit_payments").conflate().map {
        db.withTransaction {
            DepositOverview(records(), db.accounts().all().map { it.toModel() })
        }
    }.flowOn(Dispatchers.Default)

    override fun observe() = db.invalidationTracker.createFlow("deposit_terms", "deposit_plans", "deposit_actions",
        "deposit_installments", "deposit_payments").conflate().map { db.withTransaction { records() } }.flowOn(Dispatchers.Default)

    internal suspend fun records(): List<DepositRecord> {
        val contracts = dao.terms().associateBy { it.planId }
        val actions = dao.actions().groupBy { it.planId }
        val dates = dao.dates().groupBy { it.planId }
        val payments = dao.payments().groupBy { it.installmentId }
        return dao.plans().mapNotNull { p ->
            val t = contracts[p.id] ?: return@mapNotNull null
            val history = actions[p.id].orEmpty().map {
                DepositHistory(it.eventId, DepositOperation.valueOf(it.action), LocalDate.ofEpochDay(it.day),
                    Bdt(it.amount), Bdt(it.fee), it.reversed)
            }
            val days = history.associate { it.id to it.date }
            val schedule = dates.getValue(p.id).map { row ->
                val paid = payments[row.id].orEmpty()
                Installment(row.id, LocalDate.ofEpochDay(row.dueDay), Bdt(row.amountMinor),
                    paid.fold(Bdt.ZERO) { sum, part -> sum + Bdt(part.amountMinor) }, paid.maxOfOrNull { days.getValue(it.eventId) })
            }
            val terms = DepositTerms(p.id, p.accountId, t.paymentId, p.institution, LocalDate.ofEpochDay(p.startDay),
                LocalDate.ofEpochDay(p.maturityDay), schedule.first().amount, t.dueDay, schedule.size, p.annualPercent,
                p.quotedMaturityMinor?.let(::Bdt), Bdt(t.tax), Bdt(t.fees), Bdt(t.adjustment), t.frequency,
                t.compounds, t.renew, t.notes, t.previousId)
            DepositRecord(terms, schedule, history, t.closed)
        }
    }

    override suspend fun open(terms: DepositTerms, initial: DepositEvent?) {
        db.withTransaction {
            val t = terms
            val accounts = db.accounts().all().filterNot { it.isArchived }.associateBy { it.id }
            require(accounts[t.account]?.type == AccountType.DEPOSIT && accounts.getValue(t.payment).type != AccountType.DEPOSIT)
            val prior = t.previous?.let { id -> records().single { it.terms.id == id && !it.closed } }
            if (prior != null) {
                require(initial == null && t.dps == prior.terms.dps && prior.terms.account == t.account && prior.outstanding > Bdt.ZERO)
                require(t.start <= LocalDate.now(clock) && t.start >= prior.terms.start)
                require(prior.history.none { !it.reversed && it.date > t.start })
                apply(prior, DepositEvent("renew-" + t.id, RENEW, t.start, prior.outstanding))
            }
            require(!dao.active(t.account))
            wealth.addPlan(DepositPlanEntity(t.id, t.account, if (t.dps) DepositType.DPS else DepositType.FDR,
                t.bank, t.start.toEpochDay(), t.maturity.toEpochDay(), t.rate, t.quote?.poisha))
            dao.insert(DepositTermsEntity(t.id, t.payment, t.dueDay, t.frequency, t.compounds,
                t.tax.poisha, t.fees.poisha, t.adjustment.poisha, t.renew, t.notes, t.previous))
            dao.schedule(List(t.months) { InstallmentEntity(t.id + "-" + it, t.id, t.due(it).toEpochDay(), t.principal.poisha) })
            require(initial == null || initial.operation in listOf(IMPORT, LINK, PAY))
            val funding = prior?.let { DepositEvent("roll-" + t.id, ROLLOVER, t.start, it.outstanding) } ?: initial
            if (!t.dps) require(funding?.amount == t.total)
            if (funding != null) apply(records().single { it.terms.id == t.id }, funding)
        }
    }

    override suspend fun post(plan: String, event: DepositEvent) {
        require(event.operation != RENEW && event.operation != ROLLOVER)
        db.withTransaction { apply(records().single { it.terms.id == plan }, event) }
    }

    private suspend fun apply(record: DepositRecord, e: DepositEvent) {
        val t = record.terms
        val op = e.operation
        if (wealth.event(e.id) != null) throw LedgerViolation(LedgerError.DUPLICATE_ID)
        require(!record.closed && e.date >= t.start && e.date <= LocalDate.now(clock))
        require(e.amount > Bdt.ZERO || op == CLOSE)
        if (op == INTEREST) require(record.outstanding > Bdt.ZERO)
        if (op == SETTLE) require(e.amount < record.outstanding)
        if (op in listOf(PAY, IMPORT, LINK)) require(record.history.none {
            !it.reversed && it.operation == SETTLE && it.date > e.date
        })
        val stamp = if (e.date == LocalDate.now(clock)) clock.millis() else e.date.atStartOfDay(clock.zone).toInstant().toEpochMilli()
        wealth.addEvent(WealthEventEntity(e.id, WealthKind.DEPOSIT, stamp))
        suspend fun postLeg(role: LinkRole, kind: TransactionKind, from: String, amount: Bdt, to: String? = null) {
            val id = e.id + "-" + role.name
            ledger.create(LedgerEntry(id, from, kind, amount, stamp, to), t.bank)
            wealth.link(WealthLinkEntity(id, e.id, role))
        }
        if (op in listOf(PAY, IMPORT, LINK, ROLLOVER)) {
            require(e.amount <= t.total - record.paid)
            if (!t.dps) require(e.amount == t.total)
            when (op) {
                PAY -> postLeg(LinkRole.TRANSFER, TransactionKind.TRANSFER, t.payment, e.amount, t.account)
                IMPORT -> {
                    val opening = db.accounts().find(t.account)!!.openingBalanceMinor
                    val used = dao.imported(t.account).sumOf { it.toBigInteger() }
                    require(used + e.amount.poisha.toBigInteger() <= opening.toBigInteger())
                }
                LINK -> {
                    val original = requireNotNull(e.existing)
                    val entry = original.entry
                    if (ledger.find(entry.id) != original) throw LedgerViolation(LedgerError.ENTRY_CHANGED)
                    if (wealth.linked(entry.id)) throw LedgerViolation(LedgerError.LINKED)
                    require(entry.kind == TransactionKind.TRANSFER && entry.accountId == t.payment &&
                        entry.destinationAccountId == t.account && entry.amount == e.amount &&
                        Instant.ofEpochMilli(entry.occurredAtMillis).atZone(clock.zone).toLocalDate() == e.date)
                    wealth.link(WealthLinkEntity(entry.id, e.id, LinkRole.TRANSFER))
                }
                else -> Unit
            }
            var left = e.amount
            for (row in record.schedule) {
                val part = minOf(left, row.amount - row.paid)
                if (part > Bdt.ZERO) wealth.addPayment(DepositPaymentEntity(e.id, row.id, part.poisha))
                left -= part
                if (left == Bdt.ZERO) break
            }
            check(left == Bdt.ZERO)
        } else if (op == INTEREST) {
            postLeg(LinkRole.INTEREST, TransactionKind.INCOME, t.payment, e.amount)
        } else {
            require(record.history.none { !it.reversed && it.date > e.date })
            require(e.amount <= record.outstanding && (op == SETTLE || e.amount == record.outstanding))
            if (op != SETTLE) dao.close(t.id)
        }
        dao.insert(DepositActionEntity(e.id, t.id, e.date.toEpochDay(), op.name, e.amount.poisha, e.fee.poisha))
        if ((op == SETTLE || op == CLOSE) && e.amount > Bdt.ZERO)
            postLeg(LinkRole.PRINCIPAL, TransactionKind.TRANSFER, t.account, e.amount, t.payment)
        if (e.fee > Bdt.ZERO) postLeg(LinkRole.FEE, TransactionKind.EXPENSE, t.payment, e.fee)
        db.checkPrincipal(t.account, db.ledger().readSnapshot().summary().balances.getValue(t.account))
    }

    // Keep the event ID and audit row. An externally linked transfer belongs to the original ledger.
    override suspend fun reverse(plan: String, eventId: String) {
        db.withTransaction {
            val record = records().single { it.terms.id == plan && !it.closed }
            val action = record.history.single { it.id == eventId && !it.reversed }
            require(action.operation in listOf(PAY, LINK, IMPORT, INTEREST, SETTLE))
            val links = dao.links(eventId)
            dao.reverse(eventId)
            dao.unpay(eventId)
            dao.unlink(eventId)
            for (link in links.sortedByDescending { it.role == LinkRole.FEE }) {
                if (action.operation == LINK && link.role == LinkRole.TRANSFER) continue
                ledger.delete(requireNotNull(ledger.find(link.transactionId)))
            }
            val updated = records().single { it.terms.id == plan }
            require(updated.outstanding >= Bdt.ZERO)
            db.checkPrincipal(record.terms.account, db.ledger().readSnapshot().summary().balances.getValue(record.terms.account))
        }
    }
}
