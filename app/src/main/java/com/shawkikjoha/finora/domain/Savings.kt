package com.shawkikjoha.finora.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode.HALF_EVEN
import java.time.YearMonth
import java.time.ZoneId

data class Reservation(val accountId: String, val goalId: String, val name: String, val amount: Bdt)

internal data class SavingsReport(
    val accounts: List<AccountBalance>,
    val history: List<PostedTransaction>,
    val regular: BigInteger,
    val locked: BigInteger,
    val reserved: BigInteger,
    val free: BigInteger,
    val deposits: BigInteger,
    val withdrawals: BigInteger,
    val growth: BigDecimal?,
) {
    val net get() = deposits - withdrawals
    val total get() = regular + locked
}

internal fun Account.isSavings() = type == AccountType.SAVINGS || type == AccountType.DEPOSIT

internal fun AccountBalance.withdrawable(holds: List<Reservation>): BigInteger {
    if (account.type != AccountType.SAVINGS || account.archived) return BigInteger.ZERO
    val held = holds.filter { it.accountId == account.id }.sumOf { it.amount.poisha.toBigInteger() }
    return (balance.poisha.toBigInteger() - held).max(BigInteger.ZERO)
}

// Match the active savings perimeter used by the ledger. Internal transfers have two
// legs in history but cross neither side of this perimeter.
internal fun FinanceOverview.savingsReport(
    holds: List<Reservation>, month: YearMonth, zone: ZoneId,
): SavingsReport {
    val rows = accounts.rows.filter { !it.account.archived && it.account.isSavings() }
    val ids = rows.mapTo(hashSetOf()) { it.account.id }
    val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    var incoming = BigInteger.ZERO
    var outgoing = BigInteger.ZERO
    var opening = rows.filter { it.account.openedOn < month.atDay(1) }.sumOf { it.account.opening.poisha.toBigInteger() }
    val movements = history.filter { posted ->
        val entry = posted.entry
        val source = entry.accountId in ids
        val destination = entry.destinationAccountId in ids
        if (source != destination && entry.occurredAtMillis < end) {
            val amount = entry.amount.poisha.toBigInteger()
            val credit = entry.savingsChange(destination).signum() > 0
            if (entry.occurredAtMillis < start) opening += if (credit) amount else -amount
            else if (credit) incoming += amount else outgoing += amount
        }
        source || destination
    }
    val regular = rows.filter { it.account.type == AccountType.SAVINGS }
    val locked = rows.filter { it.account.type == AccountType.DEPOSIT }
    val growth = if (opening.signum() <= 0) null else
        (incoming - outgoing).toBigDecimal().movePointRight(2).divide(opening.toBigDecimal(), 2, HALF_EVEN)
    return SavingsReport(rows, movements, regular.sumOf { it.balance.poisha.toBigInteger() },
        locked.sumOf { it.balance.poisha.toBigInteger() },
        holds.filter { it.accountId in ids }.sumOf { it.amount.poisha.toBigInteger() },
        regular.sumOf { it.withdrawable(holds) }, incoming, outgoing, growth)
}

// End-of-month contributions. Evaluate the geometric sum as a rational number,
// rounding once at maturity, including when the nominal rate is very small.
internal fun projectSavings(start: Bdt, monthly: Bdt, rate: BigDecimal, months: Int): Bdt {
    require(start >= Bdt.ZERO && monthly >= Bdt.ZERO && months in 1..1200)
    require(rate.signum() >= 0 && rate.scale() in 0..12 && rate.precision() - rate.scale() <= 8)
    if (rate.signum() == 0) return start + Bdt(Math.multiplyExact(monthly.poisha, months.toLong()))
    val base = BigDecimal(1200)
    val factor = (base + rate).pow(months)
    val denominator = base.pow(months)
    val numerator = start.poisha.toBigDecimal() * factor * rate +
        monthly.poisha.toBigDecimal() * (factor - denominator) * base
    return Bdt(numerator.divide(denominator * rate, 0, HALF_EVEN).longValueExact())
}

internal fun LedgerEntry.savingsChange(destination: Boolean): BigInteger {
    val credit = destination || kind in setOf(TransactionKind.INCOME, TransactionKind.METAL_SALE,
        TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN)
    return if (credit) amount.poisha.toBigInteger() else -amount.poisha.toBigInteger()
}
