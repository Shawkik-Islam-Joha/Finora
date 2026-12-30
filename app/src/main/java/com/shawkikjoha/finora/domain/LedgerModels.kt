package com.shawkikjoha.finora.domain

import java.time.LocalDate

// Room persists enum names. Renaming an existing value requires a data migration.
enum class AccountType { CASH, BANK, MOBILE_WALLET, SAVINGS, DEPOSIT, OTHER }
enum class CategoryKind { INCOME, EXPENSE }
enum class TransactionKind { INCOME, EXPENSE, TRANSFER, METAL_BUY, METAL_SALE, ASSET_BUY, ASSET_SALE, LOAN_OUT, LOAN_IN;

    val principal get() = this == METAL_BUY || this == METAL_SALE || this == ASSET_BUY || this == ASSET_SALE ||
        this == LOAN_OUT || this == LOAN_IN
}

// Projections contain only the information needed to validate and summarize the ledger.
data class LedgerAccount(
    val id: String,
    val type: AccountType,
    val openedOn: LocalDate,
    val opening: Bdt = Bdt.ZERO,
    val archived: Boolean = false,
    val currencyCode: String = "BDT",
) {
    init {
        require(currencyCode == "BDT") { "Cannot combine currencies" }
    }
}

data class LedgerCategory(val id: String, val kind: CategoryKind, val archived: Boolean = false)

data class LedgerEntry(
    val id: String,
    val accountId: String,
    val kind: TransactionKind,
    val amount: Bdt,
    val occurredAtMillis: Long,
    val destinationAccountId: String? = null,
    val categoryId: String? = null,
)

data class LedgerSummary(
    val balances: Map<String, Bdt>,
    val income: Bdt,
    val expenses: Bdt,
    val available: Bdt,
    val savings: Bdt,
    val archived: Bdt,
    val total: Bdt,
) {
    val negativeAccountIds: Set<String> get() = balances.filterValues { it < Bdt.ZERO }.keys
}

/** A snapshot must be read consistently across all three tables, including archived rows. */
interface LedgerRepository {
    suspend fun snapshot(): LedgerSnapshot
}
