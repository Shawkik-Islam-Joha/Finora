package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.domain.*
import java.math.BigInteger
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

internal enum class ActivitySort { NEWEST, OLDEST, HIGHEST, LOWEST }
internal enum class AccountScope { ALL, ACTIVE, ARCHIVED }
internal enum class CategoryScope { ALL, CATEGORIZED, UNCATEGORIZED }
internal enum class PeriodFilter {
    ALL, TODAY, YESTERDAY, LAST_7, LAST_30, THIS_WEEK, LAST_WEEK, THIS_MONTH, LAST_MONTH, THIS_YEAR, CUSTOM
}

internal data class ActivityCalendar(
    val zone: ZoneId = ZoneId.systemDefault(),
    val today: LocalDate = LocalDate.now(zone),
    val weekStart: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek,
)

internal data class ActivityFilters(
    val kind: TransactionKind? = null,
    val accounts: Set<String> = emptySet(),
    val accountScope: AccountScope = AccountScope.ALL,
    val categories: Set<String> = emptySet(),
    val categoryScope: CategoryScope = CategoryScope.ALL,
    val period: PeriodFilter = PeriodFilter.ALL,
    val start: LocalDate? = null,
    val end: LocalDate? = null,
    val minimum: String = "",
    val maximum: String = "",
) {
    val min = Bdt.parseOrNull(minimum)
    val max = Bdt.parseOrNull(maximum)
    val validAmounts = (minimum.isBlank() || (min != null && min >= Bdt.ZERO)) &&
        (maximum.isBlank() || (max != null && max >= Bdt.ZERO)) && (min == null || max == null || min <= max)
    val validDates = period != PeriodFilter.CUSTOM || (start != null && end != null && start <= end)
    val active get() = this != ActivityFilters()

    fun days(calendar: ActivityCalendar): ClosedRange<LocalDate>? {
        val today = calendar.today
        val week = today.with(TemporalAdjusters.previousOrSame(calendar.weekStart))
        val month = today.withDayOfMonth(1)
        return when (period) {
            PeriodFilter.ALL -> null
            PeriodFilter.TODAY -> today..today
            PeriodFilter.YESTERDAY -> today.minusDays(1)..today.minusDays(1)
            PeriodFilter.LAST_7 -> today.minusDays(6)..today
            PeriodFilter.LAST_30 -> today.minusDays(29)..today
            PeriodFilter.THIS_WEEK -> week..today
            PeriodFilter.LAST_WEEK -> week.minusWeeks(1)..week.minusDays(1)
            PeriodFilter.THIS_MONTH -> month..today
            PeriodFilter.LAST_MONTH -> month.minusMonths(1)..month.minusDays(1)
            PeriodFilter.THIS_YEAR -> today.withDayOfYear(1)..today
            PeriodFilter.CUSTOM -> requireNotNull(start)..requireNotNull(end)
        }
    }
}

internal data class ActivityQuery(
    val search: String = "",
    val filters: ActivityFilters = ActivityFilters(),
    val sort: ActivitySort = ActivitySort.NEWEST,
) {
    val filtered get() = search.isNotBlank() || filters.active
}

internal class ActivityTotals {
    var income = Bdt.ZERO
        private set
    var expenses = Bdt.ZERO
        private set
    val net get() = income - expenses
    // Transfer turnover can exceed Long even when every balance fits.
    var transfers: BigInteger = BigInteger.ZERO
        private set

    fun add(entry: LedgerEntry) {
        when (entry.kind) {
            TransactionKind.INCOME -> income += entry.amount
            TransactionKind.EXPENSE -> expenses += entry.amount
            TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT, TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN -> Unit
            TransactionKind.TRANSFER -> transfers += entry.amount.poisha.toBigInteger()
        }
    }
}

internal class ActivityResults(
    val query: ActivityQuery,
    val calendar: ActivityCalendar,
    val rows: List<PostedTransaction>,
    val totals: ActivityTotals,
    val days: Map<Int, Pair<LocalDate, ActivityTotals>>,
)

private fun String.searchText(): String {
    val text = Normalizer.normalize(this, Normalizer.Form.NFC).lowercase(Locale.ROOT)
    return buildString(text.length) {
        for (c in text) when (c) {
            in '০'..'৯' -> append('0' + (c - '০'))
            '৳', ',' -> Unit
            else -> append(c)
        }
    }
}

// Strip a pasted currency code only when it prefixes an amount. Keep literal note searches.
private val currencyPrefix = BaseCurrency.entries.flatMap { listOf(it.name, it.symbol) }
    .map { Regex.escape(it.lowercase(Locale.ROOT)) }
    .joinToString("|", prefix = """(?<!\S)(?:""", postfix = """)\s*(?=[0-9])""").toRegex()
private val spaces = Regex("\\s+")
private val newest = compareByDescending<PostedTransaction> { it.entry.occurredAtMillis }.thenByDescending { it.entry.id }
private val byAmount = compareBy<PostedTransaction> { it.entry.amount }

/** One index per committed overview. Normalize text lazily, off the UI thread. */
internal class ActivityIndex(val data: FinanceOverview, val calendar: ActivityCalendar) {
    private val accounts = data.accounts.rows.associate { it.account.id to it.account }
    private val categories = data.categories.associateBy { it.id }
    private val dates by lazy {
        data.history.associate { row ->
            row.entry.id to Instant.ofEpochMilli(row.entry.occurredAtMillis).atZone(calendar.zone).toLocalDate()
        }
    }
    private val text by lazy {
        data.history.associate { row ->
            val entry = row.entry
            val target = entry.destinationAccountId?.let { accounts.getValue(it).name }.orEmpty()
            val category = entry.categoryId?.let { categories.getValue(it).name }
                ?: if (entry.kind.principal) "" else if (entry.kind == TransactionKind.TRANSFER) "→" else "uncategorized"
            val kind = when (entry.kind) {
                TransactionKind.INCOME -> "income আয়"
                TransactionKind.EXPENSE -> "expense খরচ ব্যয়"
                TransactionKind.METAL_BUY -> "metal purchase"
                TransactionKind.ASSET_BUY -> "asset purchase"
                TransactionKind.LOAN_OUT -> "loan principal out debt"
                TransactionKind.LOAN_IN -> "loan principal in debt"
                TransactionKind.METAL_SALE -> "metal sale"
                TransactionKind.ASSET_SALE -> "asset sale"
                TransactionKind.TRANSFER -> "transfer স্থানান্তর ট্রান্সফার"
            }
            entry.id to listOf(kind, accounts.getValue(entry.accountId).name, target, category,
                row.description.orEmpty(), entry.amount.decimal()).joinToString(" ").searchText()
        }
    }

    fun run(query: ActivityQuery): ActivityResults {
        val f = query.filters
        require(f.validDates && f.validAmounts)
        val range = f.days(calendar)
        val terms = query.search.searchText().replace(currencyPrefix, "").trim().split(spaces).filter { it.isNotEmpty() }.distinct()
        fun accepts(id: String): Boolean {
            if (f.accounts.isNotEmpty() && id !in f.accounts) return false
            val archived = accounts.getValue(id).archived
            return when (f.accountScope) {
                AccountScope.ALL -> true
                AccountScope.ACTIVE -> !archived
                AccountScope.ARCHIVED -> archived
            }
        }
        val rows = data.history.filterTo(ArrayList()) { row ->
            val e = row.entry
            (f.kind == null || e.kind == f.kind) &&
                (f.min == null || e.amount >= f.min) && (f.max == null || e.amount <= f.max) &&
                (range == null || dates.getValue(e.id) in range) &&
                (accepts(e.accountId) || e.destinationAccountId?.let(::accepts) == true) &&
                (f.categories.isEmpty() || e.categoryId in f.categories) &&
                when (f.categoryScope) {
                    CategoryScope.ALL -> true
                    CategoryScope.CATEGORIZED -> e.categoryId != null
                    CategoryScope.UNCATEGORIZED -> !e.kind.principal && e.kind != TransactionKind.TRANSFER && e.categoryId == null
                } && terms.all { it in text.getValue(e.id) }
        }
        when (query.sort) {
            ActivitySort.NEWEST -> Unit // The repository orders by posting time and ID descending.
            ActivitySort.OLDEST -> rows.reverse()
            ActivitySort.HIGHEST -> rows.sortWith(byAmount.reversed().then(newest))
            ActivitySort.LOWEST -> rows.sortWith(byAmount.then(newest))
        }
        val totals = ActivityTotals()
        val days = mutableMapOf<Int, Pair<LocalDate, ActivityTotals>>()
        val grouped = query.sort == ActivitySort.NEWEST || query.sort == ActivitySort.OLDEST
        var day: LocalDate? = null
        var daily = ActivityTotals()
        rows.forEachIndexed { index, row ->
            totals.add(row.entry)
            if (grouped) {
                val date = dates.getValue(row.entry.id)
                if (date != day) {
                    day = date
                    daily = ActivityTotals()
                    days[index] = date to daily
                }
                daily.add(row.entry)
            }
        }
        return ActivityResults(query, calendar, rows, totals, days)
    }
}
