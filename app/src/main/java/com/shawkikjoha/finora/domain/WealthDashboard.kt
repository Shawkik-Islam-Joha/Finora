package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.LocalDate

internal data class WealthPoint(
    val date: LocalDate,
    val summary: WealthSummary,
    val ledger: LedgerSummary,
    val metals: BigInteger,
    val realized: BigInteger,
    val unrealized: BigInteger?,
    val dividends: BigInteger,
    val staleMetalIds: List<String>,
)

internal data class WealthAgenda(val date: LocalDate, val label: String, val amount: Bdt, val deposit: Boolean = false)

internal data class WealthDashboardData(
    val point: WealthPoint,
    val history: List<WealthPoint>,
    val missing: List<String>,
    val staleMetals: List<String>,
    val locked: BigInteger,
    val monthlyNet: BigInteger,
    val reserved: BigInteger,
    val goals: List<GoalProgress>,
    val agenda: List<WealthAgenda>,
)

internal data class GoalProgress(val id: String, val label: String, val saved: BigInteger, val target: Bdt)

internal fun agenda(deposits: List<DepositRecord>, debts: List<Debt>): List<WealthAgenda> =
    buildList {
        for (plan in deposits.filterNot { it.closed }) {
            val terms = plan.terms
            plan.schedule.firstOrNull { it.paid < it.amount }?.let {
                add(WealthAgenda(it.due, "Deposit due · " + terms.bank, it.amount - it.paid, deposit = true))
            }
            add(WealthAgenda(terms.maturity, "Maturing principal · " + terms.bank, plan.outstanding, deposit = true))
        }
        for (debt in debts.filter { it.remaining > Bdt.ZERO }) {
            val next = debt.next
            val date = next?.due?.date ?: debt.terms.due ?: continue
            val action = if (debt.terms.direction == LoanDirection.LENT) "Collect" else "Pay"
            add(WealthAgenda(date, action + " · " + debt.terms.party, next?.total ?: debt.remaining))
        }
    }.sortedBy { it.date }
