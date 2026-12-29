package com.shawkikjoha.finora.domain

import kotlinx.coroutines.flow.Flow

/** Names, balances and history from the same committed database state. */
data class FinanceOverview(
    val accounts: AccountOverview,
    val categories: List<Category>,
    val history: List<PostedTransaction>,
    val reservations: List<Reservation> = emptyList(),
    val linkedTransfers: Set<String> = emptySet(),
    val lockedPrincipal: Map<String, Bdt> = emptyMap(),
    val loanLinks: Set<String> = emptySet(),
    val investmentLinks: Set<String> = emptySet(),
)

/** The exact version read from storage, including metadata outside the balance calculation. */
data class PostedTransaction(
    val entry: LedgerEntry,
    val description: String?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    companion object {
        const val DESCRIPTION_LIMIT = 500
    }
}

/**
 * History is newest first, including archived references. All amounts are positive poisha.
 * Rejected submissions throw LedgerViolation. Storage and cancellation errors propagate.
 */
interface TransactionRepository {
    suspend fun find(id: String): PostedTransaction?
    fun observeOverview(): Flow<FinanceOverview>
    fun observeAll(): Flow<List<PostedTransaction>>
    fun observeForAccount(accountId: String): Flow<List<PostedTransaction>>
    fun observeBetween(fromInclusive: Long, toExclusive: Long): Flow<List<PostedTransaction>>

    /** Allocate entry.id once per submission. Reusing a posted ID raises DUPLICATE_ID. */
    suspend fun create(entry: LedgerEntry, description: String? = null): PostedTransaction

    /** Supply the original version to detect conflicting changes. A null description clears it. */
    suspend fun update(
        original: PostedTransaction,
        entry: LedgerEntry = original.entry,
        description: String? = original.description,
    ): PostedTransaction

    suspend fun delete(original: PostedTransaction): UndoDeletion
}

/** In-memory, single-use capability issued only after a successful removal. */
fun interface UndoDeletion {
    suspend fun restore(): PostedTransaction
}
