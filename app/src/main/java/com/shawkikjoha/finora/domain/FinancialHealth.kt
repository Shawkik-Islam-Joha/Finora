package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.LocalDate

internal data class HealthReading(val title: String, val value: String, val reason: String)

internal data class HealthReview(
    val observations: List<String>,
    val readings: List<HealthReading>,
    val goals: List<GoalTrend>,
    val emptyExpenses: Boolean,
)

private fun BigInteger.bdt() = Bdt.formatPoisha(this)

// Use only observed spending days. Missing days are not zero-valued samples.
internal fun spendingVariation(days: Collection<BigInteger>): String? {
    if (days.size < 3) return null
    val count = days.size.toBigInteger()
    val total = days.sumOf { it }
    return days.sumOf { (it * count - total).abs() }.rateOf(total * count)
}

internal fun healthReview(
    report: FinancialReport, cycle: BudgetProgress?, today: LocalDate, confirmedZero: Boolean,
): HealthReview {
    val current = report.selected
    val prior = report.previous
    val period = current.period
    val last = period.endExclusive.minusDays(1)
    val notes = mutableListOf<String>()
    val readings = mutableListOf<HealthReading>()
    fun read(title: String, value: String?, reason: String) {
        readings.add(HealthReading(title, value ?: "Unavailable", reason))
    }
    val daily = current.spending.rows.groupBy { it.date }.values.map { rows -> rows.sumOf { it.amount } }
    val known = daily.isNotEmpty() || confirmedZero
    val missing = period.days - current.statements.all.lines.distinctBy { it.row.date }.size
    if (missing > 0) notes.add("No ledger entries on $missing of ${period.days} days. Check for missing records.")
    val income = current.income.total
    val spent = current.spending.total
    if (!known) notes.add("No expenses recorded. Spending is unknown until you confirm it.")
    if (known && prior.spending.rows.isNotEmpty()) {
        val delta = spent - prior.spending.total
        val direction = if (delta.signum() > 0) "higher" else "lower"
        notes.add(if (delta.signum() == 0) "Recorded spending matched the previous period."
            else "Recorded spending was ${delta.abs().bdt()} $direction than the previous period.")
        read("Spending change", delta.rateOf(prior.spending.total),
            "(${spent.bdt()} − ${prior.spending.total.bdt()}) ÷ previous spending of ${prior.spending.total.bdt()}.")
    }
    if (income.signum() > 0 && known) {
        val net = current.net
        notes.add(when (net.signum()) {
            1 -> "Recorded income exceeded expenses by ${net.bdt()}."
            -1 -> "Recorded expenses exceeded income by ${net.abs().bdt()}."
            else -> "Recorded income matched expenses."
        })
    }
    val needs = when {
        !known -> "Record expenses or confirm zero spending."
        income.signum() <= 0 -> "Requires positive recorded income."
        else -> null
    }
    read("Savings rate", current.savingsRate.takeIf { known },
        needs ?: "(Income ${income.bdt()} − expenses ${spent.bdt()}) ÷ income. Transfers and principal are excluded.")
    read("Expense-to-income ratio", spent.rateOf(income).takeIf { known },
        needs ?: "Expenses ${spent.bdt()} ÷ income ${income.bdt()}.")
    val openingDebt = current.opening.summary.liabilities.poisha.toBigInteger()
    val closingDebt = current.closing.summary.liabilities.poisha.toBigInteger()
    if (openingDebt != closingDebt) {
        val direction = if (closingDebt < openingDebt) "fell" else "rose"
        notes.add("Outstanding debt $direction from ${openingDebt.bdt()} to ${closingDebt.bdt()}. Recorded principal repaid: ${current.repaid.bdt()}.")
    }
    read("Repayment burden", current.debtService.rateOf(income).takeIf { current.debtService.signum() > 0 },
        when {
            current.debtService.signum() == 0 -> "No borrower payments recorded."
            income.signum() == 0 -> "Recorded payments of ${current.debtService.bdt()} require positive income for a ratio."
            else -> "Borrower payments ${current.debtService.bdt()} ÷ income ${income.bdt()}. Includes principal, interest and fees. Excludes write-offs."
        })
    val liquid = current.closing.ledger.available.poisha.toBigInteger()
    val enough = period.days >= 7 && daily.size >= 3 && liquid.signum() >= 0 &&
        current.closing.ledger.balances.isNotEmpty()
    read("Emergency coverage", if (enough) "${liquid * period.days.toBigInteger() / spent} days" else null,
        if (enough) "Available funds ${liquid.bdt()} ÷ (${spent.bdt()} recorded expenses ÷ ${period.days} days). Excludes savings, deposits and archived accounts. Missing expenses can inflate this estimate."
        else "Needs nonnegative available funds, at least 7 days and 3 spending days.")
    val start = current.opening.summary.netWide
    val end = current.closing.summary.netWide
    val stale = current.opening.staleMetalIds.isNotEmpty() || current.closing.staleMetalIds.isNotEmpty()
    if (start == null || end == null || stale || start.signum() <= 0) {
        read("Wealth growth", null, "Needs complete valuations, current metal prices and positive opening net worth.")
    } else {
        read("Wealth growth", (end - start).rateOf(start),
            "(Closing ${end.bdt()} − opening ${start.bdt()}) ÷ opening net worth. Includes new account balances.")
    }
    val variation = spendingVariation(daily)
    read("Spending consistency", variation?.let { "$it variation" },
        if (variation == null) "Needs at least 3 days with recorded expenses."
        else "Mean absolute deviation ÷ mean daily spending (${spent.mean(daily.size.toLong())?.bdt()} across ${daily.size} spending days). Lower means more consistent.")
    if (cycle == null || cycle.plan.archived || !cycle.plan.period.containsDate(last)) {
        read("Budget adherence", null, "No active saved cycle covers $last.")
    } else {
        val pace = BudgetTracking(cycle, last)
        val amount = cycle.analytics.totals.expenses
        val limit = cycle.adjusted
        val window = "${cycle.plan.period.start} to $last · ${pace.elapsed} of ${pace.days} days"
        val supported = limit.signum() > 0 && (amount.signum() > 0 ||
            (confirmedZero && period.start <= cycle.plan.period.start))
        read("Budget adherence", if (supported) "${amount.rateOf(limit)} used" else null,
            if (supported) "$window. Spending ${amount.bdt()} ÷ budget after rollover ${limit.bdt()}. Time elapsed: ${pace.elapsed.toBigInteger().rateOf(pace.days.toBigInteger())}."
            else "$window. Needs a positive adjusted limit and recorded or confirmed spending.")
        if (supported) {
            if (amount > limit) notes.add("Recorded spending is ${(amount - limit).bdt()} over the cycle budget.")
            else if (pace.abovePace) notes.add("Budget use is ahead of the elapsed share of the cycle.")
            val projected = pace.projected
            if (last == today && pace.elapsed in 7L until pace.days && projected != null &&
                current.spending.rows.map { it.date }.distinct().count { cycle.plan.period.containsDate(it) } >= 3) {
                read("Projected cycle spending", projected.bdt(),
                    "${amount.bdt()} ÷ ${pace.elapsed} elapsed days × ${pace.days} cycle days. Assumes the recorded pace continues.")
                if (projected > limit) notes.add("At this pace, spending could exceed the cycle budget by ${(projected - limit).bdt()}.")
            }
        }
    }
    return HealthReview(notes, readings, current.goals, daily.isEmpty())
}
