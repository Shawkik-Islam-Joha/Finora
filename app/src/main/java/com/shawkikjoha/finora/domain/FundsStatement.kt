package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

internal enum class StatementRange { MONTH, YEAR, CUSTOM }

internal fun StatementRange.period(anchor: LocalDate, today: LocalDate, from: LocalDate): ReportPeriod {
    val day = minOf(anchor, today)
    val start = when (this) {
        StatementRange.MONTH -> day.withDayOfMonth(1)
        StatementRange.YEAR -> day.withDayOfYear(1)
        StatementRange.CUSTOM -> minOf(from, day)
    }
    val last = when (this) {
        StatementRange.MONTH -> YearMonth.from(day).atEndOfMonth()
        StatementRange.YEAR -> day.withDayOfYear(day.lengthOfYear())
        StatementRange.CUSTOM -> day
    }
    return ReportPeriod(start, minOf(last, today).plusDays(1))
}

internal fun StatementRange.comparison(period: ReportPeriod): Comparison {
    val previous = when (this) {
        StatementRange.CUSTOM -> period.previous()
        else -> {
            val start = if (this == StatementRange.MONTH) period.start.minusMonths(1) else period.start.minusYears(1)
            val full = period.endExclusive == if (this == StatementRange.MONTH)
                period.start.plusMonths(1) else period.start.plusYears(1)
            ReportPeriod(start, if (full) period.start else minOf(period.start, start.plusDays(period.days)))
        }
    }
    return Comparison(period, previous, DayOfWeek.MONDAY)
}

internal data class FundsLine(val row: AnalysisEntry, val destination: String?) {
    val entry get() = row.transaction.entry
    fun delta(account: String?): BigInteger = when (entry.kind) {
        TransactionKind.INCOME, TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE,
        TransactionKind.LOAN_IN -> row.amount
        TransactionKind.EXPENSE, TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY,
        TransactionKind.LOAN_OUT -> -row.amount
        TransactionKind.TRANSFER -> when (account) {
            null -> BigInteger.ZERO
            entry.destinationAccountId -> row.amount
            else -> -row.amount
        }
    }
}

internal class FundsStatement(
    val opening: BigInteger, val introduced: BigInteger, val closing: BigInteger,
    val lines: List<FundsLine>, val account: String? = null,
) {
    val byKind = lines.groupBy { it.entry.kind }
    private fun total(kind: TransactionKind) = byKind[kind].orEmpty().sumOf { it.row.amount }
    val income = total(TransactionKind.INCOME)
    val expenses = total(TransactionKind.EXPENSE)
    val principal = lines.sumOf { if (it.entry.kind.principal) it.delta(account) else BigInteger.ZERO }
    val transfers = byKind[TransactionKind.TRANSFER].orEmpty().sumOf { it.delta(account) }
    val difference = closing - (opening + introduced + income - expenses + principal + transfers)
}

internal class StatementBook(
    accounts: List<LedgerAccount>, names: Map<String, String>, period: ReportPeriod,
    before: LedgerSummary, after: LedgerSummary, lines: List<FundsLine>,
) {
    private val included = accounts.filter { it.id in after.balances }
    val labels = included.associate { it.id to (names.getValue(it.id) + if (it.archived) " · Archived" else "") }
    private val added = included.filter { period.containsDate(it.openedOn) }
        .associate { it.id to it.opening.poisha.toBigInteger() }
    val all = FundsStatement(before.total.poisha.toBigInteger(), added.values.sumOf { it },
        after.total.poisha.toBigInteger(), lines)
    val individual: Map<String, FundsStatement>
    init {
        // A transfer belongs to both account statements but only once in the combined ledger.
        val index = mutableMapOf<String, MutableList<FundsLine>>()
        for (line in lines) {
            index.getOrPut(line.entry.accountId) { mutableListOf() }.add(line)
            line.entry.destinationAccountId?.let { index.getOrPut(it) { mutableListOf() }.add(line) }
        }
        individual = labels.keys.associateWith { id ->
            FundsStatement((before.balances[id] ?: Bdt.ZERO).poisha.toBigInteger(),
                added[id] ?: BigInteger.ZERO, after.balances.getValue(id).poisha.toBigInteger(),
                index[id].orEmpty(), id)
        }
    }
}
