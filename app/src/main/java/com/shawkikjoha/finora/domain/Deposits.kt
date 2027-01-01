package com.shawkikjoha.finora.domain

import java.math.BigDecimal
import java.math.RoundingMode.HALF_EVEN
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow

enum class DepositOperation { PAY, IMPORT, LINK, INTEREST, SETTLE, ROLLOVER, RENEW, CLOSE }
enum class DueStatus { UPCOMING, DUE, PARTIAL, ADVANCE, PAID, MISSED, OVERDUE }

data class DepositTerms(
    val id: String, val account: String, val payment: String, val bank: String,
    val start: LocalDate, val maturity: LocalDate, val principal: Bdt,
    val dueDay: Int = 0, val months: Int = 1, val rate: String = "0",
    val quote: Bdt? = null, val tax: Bdt = Bdt.ZERO, val fees: Bdt = Bdt.ZERO,
    val adjustment: Bdt = Bdt.ZERO, val frequency: Int = 0, val compounds: Int = 0,
    val renew: Boolean = false, val notes: String = "", val previous: String? = null,
) {
    val dps get() = dueDay != 0
    val total get() = Bdt(Math.multiplyExact(principal.poisha, months.toLong()))
    init {
        require(id.isNotBlank() && account != payment && bank.isNotBlank() && bank.length <= 80 && notes.length <= 500)
        require(start < maturity && maturity <= start.plusYears(100) && principal > Bdt.ZERO)
        require(months in 1..1200 && dueDay in 0..31 && (dps || months == 1))
        require(rate.matches(Regex("""[0-9]{1,8}(?:\.[0-9]{1,12})?""")))
        require((quote ?: Bdt.ZERO) >= Bdt.ZERO && tax >= Bdt.ZERO && fees >= Bdt.ZERO)
        require(frequency in listOf(0,1,3,6,12) && compounds in listOf(0,1,3,6,12))
        require(due(months - 1) <= maturity)
        require(total > Bdt.ZERO)
    }

    // Use the original day for every month so February does not shift later payments.
    fun due(index: Int): LocalDate {
        if (!dps) return start
        fun date(m: YearMonth) = m.atDay(minOf(dueDay, m.lengthOfMonth()))
        val first = YearMonth.from(start)
        return date(first.plusMonths(index.toLong() + if (date(first) < start) 1 else 0))
    }

    // ACT/365 for simple interest and incomplete periods. Compound at calendar anniversaries.
    fun estimatedProceeds(): Bdt {
        val gross = quote?.poisha?.toBigDecimal() ?: run {
            val r = rate.toBigDecimal()
            val base = BigDecimal(36500)
            val p = principal.poisha.toBigDecimal()
            if (compounds == 0 || dps) {
                val days = (0 until months).sumOf { ChronoUnit.DAYS.between(due(it), maturity) }
                total.poisha.toBigDecimal() + (p * r * days.toBigDecimal()).divide(base, 0, HALF_EVEN)
            } else {
                var n = ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(maturity)).toInt() / compounds
                if (start.plusMonths(n.toLong() * compounds) > maturity) n--
                val stub = ChronoUnit.DAYS.between(start.plusMonths(n.toLong() * compounds), maturity)
                val divisor = BigDecimal(1200 / compounds)
                (p * (divisor + r).pow(n) * (base + r * stub.toBigDecimal()))
                    .divide(divisor.pow(n) * base, 0, HALF_EVEN)
            }
        }
        return Bdt((gross + adjustment.poisha.toBigDecimal() - tax.poisha.toBigDecimal() -
            fees.poisha.toBigDecimal()).longValueExact())
    }
}

data class DepositEvent(val id: String, val operation: DepositOperation, val date: LocalDate,
    val amount: Bdt, val fee: Bdt = Bdt.ZERO, val existing: PostedTransaction? = null) {
    init {
        require(id.isNotBlank() && amount >= Bdt.ZERO && fee >= Bdt.ZERO)
        require((operation == DepositOperation.LINK) == (existing != null))
    }
}

data class Installment(val id: String, val due: LocalDate, val amount: Bdt, val paid: Bdt, val last: LocalDate?) {
    fun status(today: LocalDate) = when {
        paid == amount -> if (last != null && last < due) DueStatus.ADVANCE else DueStatus.PAID
        paid > Bdt.ZERO -> DueStatus.PARTIAL
        due > today -> DueStatus.UPCOMING
        due == today -> DueStatus.DUE
        due.plusMonths(1) <= today -> DueStatus.MISSED
        else -> DueStatus.OVERDUE
    }
}

data class DepositHistory(val id: String, val operation: DepositOperation, val date: LocalDate,
    val amount: Bdt, val fee: Bdt, val reversed: Boolean)

data class DepositRecord(val terms: DepositTerms, val schedule: List<Installment>,
    val history: List<DepositHistory>, val closed: Boolean) {
    val paid = schedule.fold(Bdt.ZERO) { sum, row -> sum + row.paid }
    val outstanding = paid - history.filter { !it.reversed && it.operation in
        listOf(DepositOperation.SETTLE, DepositOperation.CLOSE, DepositOperation.RENEW) }
        .fold(Bdt.ZERO) { sum, row -> sum + row.amount }
    val interest = history.filter { !it.reversed && it.operation == DepositOperation.INTEREST }
        .sumOf { it.amount.poisha.toBigInteger() }
}

data class DepositOverview(val records: List<DepositRecord>, val accounts: List<Account>)

interface DepositRepository {
    fun observeOverview(): Flow<DepositOverview>
    fun observe(): Flow<List<DepositRecord>>
    suspend fun open(terms: DepositTerms, initial: DepositEvent? = null)
    suspend fun post(plan: String, event: DepositEvent)
    suspend fun reverse(plan: String, eventId: String)
}
