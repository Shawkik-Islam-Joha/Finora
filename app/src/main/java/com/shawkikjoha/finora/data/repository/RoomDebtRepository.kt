package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

class RoomDebtRepository(private val db: FinoraDatabase, private val clock: Clock? = null) {
    private val local get() = clock ?: Clock.systemDefaultZone()
    private val dao = db.debts()
    private val wealth = db.wealth()
    private val ledger = RoomTransactionRepository(db, clock)

    fun observe() = db.invalidationTracker.createFlow("loans", "counterparties", "loan_terms", "loan_dues",
        "repayments", "loan_receipts", "wealth_links").conflate()
        .map { db.withTransaction { records() } }.flowOn(Dispatchers.Default)

    internal suspend fun records(): List<Debt> {
        val people = dao.parties().associateBy { it.id }
        val terms = dao.terms().associateBy { it.loanId }
        val dues = dao.dues().groupBy { it.loanId }
        val payments = wealth.postedRepayments(Long.MAX_VALUE).groupBy { it.loanId }
        val receipts = dao.receipts().associateBy { it.eventId }
        val events = dao.events().associateBy { it.id }
        return wealth.loans().map { loan ->
            val extra = terms[loan.id]
            val schedule = dues[loan.id].orEmpty().map {
                LoanDue(LocalDate.ofEpochDay(it.dueDay), Bdt(it.principalMinor), Bdt(it.interestMinor), Bdt(it.feeMinor))
            }
            val contract = DebtTerms(loan.id, people.getValue(loan.counterpartyId).name, loan.direction,
                Bdt(extra?.originalMinor ?: loan.principalMinor), Bdt(loan.principalMinor), LocalDate.ofEpochDay(loan.startDay),
                loan.dueDay?.let(LocalDate::ofEpochDay), extra?.accountId, extra?.funded == true, extra?.notes.orEmpty(),
                extra?.method?.let(LoanMethod::valueOf) ?: LoanMethod.PERSONAL,
                extra?.frequency?.let(LoanFrequency::valueOf) ?: LoanFrequency.MONTHLY, loan.annualPercent.toBigDecimal(), schedule)
            val history = payments[loan.id].orEmpty().map { row ->
                val meta = receipts[row.eventId]
                val day = meta?.let { LocalDate.ofEpochDay(it.day) } ?: events[row.eventId]?.let {
                    Instant.ofEpochMilli(it.occurredAtMillis).atZone(local.zone).toLocalDate()
                } ?: contract.issue
                DebtPayment(row.eventId, day, Bdt(row.principalMinor), Bdt(row.interestMinor), Bdt(row.feeMinor),
                    meta?.accountId, meta?.note.orEmpty(), meta?.writeOff == true, meta?.installment)
            }
            Debt(contract, history, extra?.archived == true, loan.openingEventId == loan.id && extra != null)
        }
    }

    private suspend fun current(old: Debt) {
        if (records().singleOrNull { it.terms.id == old.terms.id } != old) throw LedgerViolation(LedgerError.ENTRY_CHANGED)
    }

    private suspend fun event(id: String, day: LocalDate, previous: String? = null): Long {
        if (wealth.event(id) != null) throw LedgerViolation(LedgerError.DUPLICATE_ID)
        val time = local
        val start = day.atStartOfDay(time.zone).toInstant().toEpochMilli()
        val prior = previous?.let { wealth.event(it)?.occurredAtMillis }
        val at = if (prior == null) start else maxOf(start, Math.addExact(prior, 1L))
        require(at <= time.millis() && Instant.ofEpochMilli(at).atZone(time.zone).toLocalDate() == day)
        wealth.addEvent(WealthEventEntity(id, WealthKind.LOAN, at))
        return at
    }

    private suspend fun leg(id: String, account: String, at: Long, role: LinkRole, kind: TransactionKind,
        amount: Bdt, memo: String) {
        if (amount == Bdt.ZERO) return
        require(db.accounts().find(account)?.type != AccountType.DEPOSIT)
        val entry = LedgerEntry("loan-$id-${role.name}", account, kind, amount, at)
        if (kind.principal) ledger.postPrincipal(entry, memo) else ledger.create(entry, memo)
        wealth.link(WealthLinkEntity(entry.id, id, role))
    }

    private fun DebtTerms.row(archived: Boolean) = LoanTermsEntity(id, original.poisha, account, funded,
        method.name, frequency.name, notes, archived)

    suspend fun open(t: DebtTerms) {
        db.withTransaction {
            val today = LocalDate.now(local)
            require(t.issue <= today && (!t.funded || t.issue == today))
            if (t.method != LoanMethod.PERSONAL && t.method != LoanMethod.MANUAL) {
                require(loanSchedule(t.opening, t.schedule.first().date, t.schedule.size, t.frequency, t.method,
                    t.rate, t.schedule.first().fee) == t.schedule)
            }
            t.account?.let {
                val account = requireNotNull(db.accounts().find(it))
                require(!account.isArchived && account.type != AccountType.DEPOSIT)
            }
            val at = event(t.id, t.issue)
            val name = t.party.trim()
            val party = dao.parties().firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
                ?: CounterpartyEntity("party-" + t.id, name).also { wealth.addCounterparty(it) }
            wealth.addLoan(LoanEntity(t.id, party.id, t.direction, t.opening.poisha, t.issue.toEpochDay(),
                t.due?.toEpochDay(), t.id, t.rate.plain()))
            dao.insert(t.row(false))
            dao.schedule(t.schedule.mapIndexed { i, d ->
                LoanDueEntity(t.id, i + 1, d.date.toEpochDay(), d.principal.poisha, d.interest.poisha, d.fee.poisha)
            })
            if (t.funded) {
                val lent = t.direction == LoanDirection.LENT
                leg(t.id, requireNotNull(t.account), at, LinkRole.PRINCIPAL,
                    if (lent) TransactionKind.LOAN_OUT else TransactionKind.LOAN_IN, t.opening,
                    (if (lent) "Lent to " else "Borrowed from ") + party.name)
            }
            RoomWealthRepository(db, clock).summary().netWorth
        }
    }

    suspend fun pay(old: Debt, payment: DebtPayment) {
        db.withTransaction {
            current(old)
            old.add(payment, LocalDate.now(local))
            val t = old.terms
            val p = payment
            val at = event(p.id, p.day, old.history.lastOrNull()?.id ?: t.id.takeIf { old.managed })
            wealth.addRepayment(RepaymentEntity(p.id, t.id, p.principal.poisha, p.interest.poisha, p.fee.poisha))
            dao.insert(LoanReceiptEntity(p.id, p.day.toEpochDay(), p.account, p.note, p.writeOff, p.installment))
            if (!p.writeOff) {
                val account = requireNotNull(p.account)
                val collect = t.direction == LoanDirection.LENT
                leg(p.id, account, at, LinkRole.PRINCIPAL, if (collect) TransactionKind.LOAN_IN else TransactionKind.LOAN_OUT,
                    p.principal, (if (collect) "Collected from " else "Repaid to ") + t.party)
                leg(p.id, account, at, LinkRole.INTEREST, if (collect) TransactionKind.INCOME else TransactionKind.EXPENSE,
                    p.interest, "Loan interest · " + t.party)
                leg(p.id, account, at, LinkRole.FEE, TransactionKind.EXPENSE, p.fee, "Loan fee · " + t.party)
            }
            RoomWealthRepository(db, clock).summary().netWorth
        }
    }

    suspend fun update(old: Debt, notes: String, archived: Boolean) {
        db.withTransaction {
            current(old)
            require(!archived || old.remaining == Bdt.ZERO)
            val row = old.terms.copy(notes = notes.trim()).row(archived)
            if (dao.terms().any { it.loanId == row.loanId }) check(dao.update(row) == 1) else dao.insert(row)
        }
    }

    // Remove only postings owned by this receipt. Validate the final balance after
    // all legs change so an intermediate debit cannot invalidate a safe correction.
    private suspend fun removeLast(old: Debt) {
        current(old)
        require(!old.archived)
        val last = old.history.lastOrNull()
        val id = last?.id ?: old.terms.id
        if (last == null) require(old.managed)
        else require(dao.removeReceipt(id) == 1)
        val links = db.deposits().links(id)
        db.deposits().unlink(id)
        for (link in links) check(db.transactions().deleteById(link.transactionId) == 1)
        if (last != null) check(dao.removePayment(id) == 1)
        else {
            dao.removeDues(id)
            dao.removeTerms(id)
            check(dao.removeLoan(id) == 1)
        }
        // Retain the event ID so a delayed retry cannot recreate the old payment.
    }

    private suspend fun verifyRemoval(old: Debt) {
        val account = old.history.lastOrNull()?.account ?: old.terms.account
        val totals = db.ledger().readSnapshot().summary()
        if (account != null) db.checkReservation(account, totals.balances.getValue(account))
        RoomWealthRepository(db, clock).summary().netWorth
    }

    suspend fun correct(old: Debt, replacement: DebtPayment) {
        db.withTransaction {
            val last = requireNotNull(old.history.lastOrNull())
            require(last.writeOff == replacement.writeOff)
            removeLast(old)
            pay(old.copy(history = old.history.dropLast(1)), replacement)
            verifyRemoval(old)
        }
    }

    suspend fun reverse(old: Debt) {
        db.withTransaction {
            removeLast(old)
            verifyRemoval(old)
        }
    }
}
