package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class LedgerError {
    BLANK_ID, DUPLICATE_ID, NON_POSITIVE_AMOUNT,
    ACCOUNT_MISSING, ACCOUNT_ARCHIVED, BEFORE_OPENING,
    DESTINATION_REQUIRED, UNEXPECTED_DESTINATION, SAME_ACCOUNT, TRANSFER_CATEGORY,
    CATEGORY_MISSING, CATEGORY_ARCHIVED, CATEGORY_KIND_MISMATCH,
    ENTRY_CHANGED, LINKED, RESERVED, FUTURE_POSTING, DESCRIPTION_TOO_LONG, OVERFLOW,
}

class LedgerViolation(val reason: LedgerError) : IllegalArgumentException(reason.name)

/** Pure, all-time ledger. Read each entry once, regardless of the number of accounts. */
class LedgerSnapshot(
    accounts: List<LedgerAccount>,
    categories: List<LedgerCategory>,
    entries: List<LedgerEntry>,
) {
    private val accountsById = accounts.uniqueById { it.id }
    private val categoriesById = categories.uniqueById { it.id }
    private val entriesById = entries.uniqueById { it.id }

    /** Historical entries stay valid after archiving or a change of device time zone. */
    fun summary(): LedgerSummary = calculate(null)

    /** Validate a new submission and show its impact without changing this snapshot. */
    fun previewNew(entry: LedgerEntry, zone: ZoneId): LedgerSummary {
        if (entry.id.isBlank()) throw LedgerViolation(LedgerError.BLANK_ID)
        if (entry.id in entriesById) throw LedgerViolation(LedgerError.DUPLICATE_ID)
        val day = Instant.ofEpochMilli(entry.occurredAtMillis).atZone(zone).toLocalDate()
        validate(entry, day)
        return calculate(entry)
    }

    // Validate in file order without rebuilding history for every row. A rejected
    // candidate never advances the running projection.
    internal inner class ImportBatch(private val zone: ZoneId, private val minimum: Map<String, Bdt>) {
        private var running = Totals(baseline)
        private val ids = mutableSetOf<String>()

        fun accept(entry: LedgerEntry): LedgerSummary {
            if (entry.id.isBlank()) throw LedgerViolation(LedgerError.BLANK_ID)
            if (entry.id in entriesById || entry.id in ids) throw LedgerViolation(LedgerError.DUPLICATE_ID)
            if (entry.kind.principal) throw LedgerViolation(LedgerError.LINKED)
            validate(entry, Instant.ofEpochMilli(entry.occurredAtMillis).atZone(zone).toLocalDate())
            val candidate = Totals(running).also { it.applyEntry(entry) }
            val result = report(candidate, accountsById)
            val floor = minimum[entry.accountId] ?: Bdt.ZERO
            if (floor > Bdt.ZERO && result.balances.getValue(entry.accountId) < floor)
                throw LedgerViolation(LedgerError.RESERVED)
            ids.add(entry.id)
            running = candidate
            return result
        }
    }

    /** Replace the matching row once. Removing it first could cause a false intermediate overflow. */
    fun previewEdit(entry: LedgerEntry, zone: ZoneId): LedgerSummary {
        val original = entriesById[entry.id] ?: throw LedgerViolation(LedgerError.ENTRY_CHANGED)
        if (entry == original) return summary()
        val day = Instant.ofEpochMilli(entry.occurredAtMillis).atZone(zone).toLocalDate()
        validate(entry, day, original)
        return calculate(entry)
    }

    private fun validate(entry: LedgerEntry, postingDay: LocalDate?, original: LedgerEntry? = null) {
        if (entry.amount <= Bdt.ZERO) throw LedgerViolation(LedgerError.NON_POSITIVE_AMOUNT)
        // Travelling must not shift the opening-date check for a retained posting.
        val retained = original?.takeIf { it.occurredAtMillis == entry.occurredAtMillis }
        checkAccount(entry.accountId, postingDay, retained)
        val destination = entry.destinationAccountId
        if (entry.kind == TransactionKind.TRANSFER) {
            if (destination.isNullOrBlank()) throw LedgerViolation(LedgerError.DESTINATION_REQUIRED)
            if (destination == entry.accountId) throw LedgerViolation(LedgerError.SAME_ACCOUNT)
            if (entry.categoryId != null) throw LedgerViolation(LedgerError.TRANSFER_CATEGORY)
            checkAccount(destination, postingDay, retained)
            return
        }
        if (destination != null) throw LedgerViolation(LedgerError.UNEXPECTED_DESTINATION)
        val id = entry.categoryId ?: return
        if (entry.kind.principal) throw LedgerViolation(LedgerError.CATEGORY_KIND_MISMATCH)
        val category = categoriesById[id] ?: throw LedgerViolation(LedgerError.CATEGORY_MISSING)
        if (postingDay != null && category.archived) throw LedgerViolation(LedgerError.CATEGORY_ARCHIVED)
        val expected = if (entry.kind == TransactionKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        if (category.kind != expected) throw LedgerViolation(LedgerError.CATEGORY_KIND_MISMATCH)
    }

    private fun checkAccount(id: String, postingDay: LocalDate?, retained: LedgerEntry?) {
        val account = accountsById[id] ?: throw LedgerViolation(LedgerError.ACCOUNT_MISSING)
        if (postingDay == null) return
        if (account.archived) throw LedgerViolation(LedgerError.ACCOUNT_ARCHIVED)
        if (id == retained?.accountId || id == retained?.destinationAccountId) return
        if (postingDay < account.openedOn) throw LedgerViolation(LedgerError.BEFORE_OPENING)
    }

    // Use wide intermediates so traversal order cannot cause spurious overflow.
    // Every returned balance and aggregate must still fit the signed storage type.
    private inner class Totals(base: Totals? = null) {
        val amounts: MutableMap<String, BigInteger> = base?.amounts?.toMutableMap()
            ?: accountsById.mapValuesTo(mutableMapOf()) { it.value.opening.wide() }
        var income: BigInteger = base?.income ?: BigInteger.ZERO
        var expenses: BigInteger = base?.expenses ?: BigInteger.ZERO

        fun applyEntry(entry: LedgerEntry, reverse: Boolean = false) {
            val amount = if (reverse) -entry.amount.wide() else entry.amount.wide()
            val source = entry.accountId
            val previous = amounts.getValue(source)
            when (entry.kind) {
                TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT -> amounts[source] = previous - amount
                TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN -> amounts[source] = previous + amount
                TransactionKind.INCOME -> {
                    amounts[source] = previous + amount
                    income += amount
                }
                TransactionKind.EXPENSE -> {
                    amounts[source] = previous - amount
                    expenses += amount
                }
                TransactionKind.TRANSFER -> {
                    val target = requireNotNull(entry.destinationAccountId)
                    amounts[source] = previous - amount
                    amounts[target] = amounts.getValue(target) + amount
                }
            }
        }

    }

    // Each snapshot owns an immutable baseline. Repeated previews copy only account totals.
    private val baseline by lazy {
        Totals().also { totals ->
            for (entry in entriesById.values) {
                validate(entry, postingDay = null)
                totals.applyEntry(entry)
            }
        }
    }

    private fun calculate(candidate: LedgerEntry?): LedgerSummary {
        val totals = if (candidate == null) baseline else Totals(baseline).also { next ->
            entriesById[candidate.id]?.let { next.applyEntry(it, reverse = true) }
            next.applyEntry(candidate)
        }
        return report(totals, accountsById)
    }

    /** Each event enters the first applicable period exactly once, even for unordered input.
     * Both transfer endpoints must be open before either leg appears. */
    internal fun history(days: List<LocalDate>, cutoffs: List<Long>): List<LedgerSummary> {
        require(days.size == cutoffs.size && days.zipWithNext().all { it.first < it.second })
        require(cutoffs.zipWithNext().all { it.first <= it.second })
        val periods = List(days.size) { mutableListOf<LedgerEntry>() }
        val first = accountsById.mapValues { (_, account) ->
            days.indexOfFirst { it >= account.openedOn }.let { if (it < 0) days.size else it }
        }
        for (entry in entriesById.values) {
            val period = cutoffs.indexOfFirst { it >= entry.occurredAtMillis }
            if (period < 0) continue
            validate(entry, postingDay = null)
            val start = maxOf(period, first.getValue(entry.accountId),
                entry.destinationAccountId?.let(first::getValue) ?: 0)
            periods.getOrNull(start)?.add(entry)
        }
        val totals = Totals()
        return days.mapIndexed { i, day ->
            for (entry in periods[i]) totals.applyEntry(entry)
            report(totals, accountsById.filterValues { it.openedOn <= day })
        }
    }

    private fun report(totals: Totals, included: Map<String, LedgerAccount>): LedgerSummary {
        val amounts = totals.amounts
        var available = BigInteger.ZERO
        var savings = BigInteger.ZERO
        var archived = BigInteger.ZERO
        for ((id, account) in included) {
            val amount = amounts.getValue(id)
            when {
                account.archived -> archived += amount
                account.type == AccountType.SAVINGS || account.type == AccountType.DEPOSIT -> savings += amount
                else -> available += amount
            }
        }
        return LedgerSummary(
            balances = included.mapValues { amounts.getValue(it.key).checkedBdt() },
            income = totals.income.checkedBdt(),
            expenses = totals.expenses.checkedBdt(),
            available = available.checkedBdt(),
            savings = savings.checkedBdt(),
            archived = archived.checkedBdt(),
            total = (available + savings + archived).checkedBdt(),
        )
    }
}

private fun Bdt.wide() = BigInteger.valueOf(poisha)

private fun BigInteger.checkedBdt(): Bdt {
    if (bitLength() > 63) throw ArithmeticException("BDT amount exceeds signed 64-bit range")
    return Bdt(toLong())
}

private fun <T : Any> List<T>.uniqueById(idOf: (T) -> String): Map<String, T> {
    val result = mutableMapOf<String, T>()
    for (row in this) {
        val id = idOf(row)
        if (id.isBlank()) throw LedgerViolation(LedgerError.BLANK_ID)
        if (result.put(id, row) != null) throw LedgerViolation(LedgerError.DUPLICATE_ID)
    }
    return result
}
