package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.domain.FinanceOverview
import com.shawkikjoha.finora.domain.LedgerCategory
import com.shawkikjoha.finora.domain.LedgerEntry
import com.shawkikjoha.finora.domain.LedgerSummary
import com.shawkikjoha.finora.domain.LedgerError
import com.shawkikjoha.finora.domain.LedgerViolation
import com.shawkikjoha.finora.domain.PostedTransaction
import com.shawkikjoha.finora.domain.TransactionRepository
import com.shawkikjoha.finora.domain.UndoDeletion
import java.time.Clock
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class RoomTransactionRepository(
    private val db: FinoraDatabase,
    private val clock: Clock? = null,
) : TransactionRepository {
    private val dao = db.transactions()

    override suspend fun find(id: String): PostedTransaction? = dao.find(id)?.toModel()

    override fun observeOverview(): Flow<FinanceOverview> =
        db.invalidationTracker.createFlow("accounts", "categories", "transactions", "goal_allocations", "goals", "deposit_terms", "deposit_actions", "wealth_links")
            .conflate()
            .map {
                db.withTransaction {
                    val accounts = db.accounts().all().map { it.toModel() }
                    val categories = db.categories().initializedRows().map { it.toCategory() }
                        .sortedBy { it.name.lowercase() }
                    // Bound temporary entity allocations and keep all pages in this read transaction.
                    val history = ArrayList<PostedTransaction>()
                    val size = 512
                    var page = dao.firstPage(size)
                    while (true) {
                        page.mapTo(history) { it.toModel() }
                        if (page.size < size) break
                        val cursor = page.last()
                        page = dao.nextPage(cursor.occurredAtMillis, cursor.id, size)
                    }
                    val overview = accounts.overview(
                        categories.map { LedgerCategory(it.id, it.kind, it.archived) },
                        history.map { it.entry },
                    )
                    val locked = accounts.filter { it.type == com.shawkikjoha.finora.domain.AccountType.DEPOSIT }
                        .associate { it.id to db.principalHeld(it.id) }.filterValues { it > Bdt.ZERO }
                    FinanceOverview(overview, categories, history, RoomWealthRepository(db).reservations(),
                        db.deposits().linkedTransfers().toSet(), locked, db.debts().linkedIds().toSet(), db.wealth().investmentLinks().toSet())
                }
            }
            .flowOn(Dispatchers.Default)

    override fun observeAll() = dao.observeAll().toHistory()

    override fun observeForAccount(accountId: String) = dao.observeForAccount(accountId).toHistory()

    override fun observeBetween(fromInclusive: Long, toExclusive: Long) =
        dao.observeBetween(fromInclusive, toExclusive).toHistory()

    override suspend fun create(entry: LedgerEntry, description: String?): PostedTransaction =
        post(entry, description, principal = false)

    internal suspend fun postPrincipal(entry: LedgerEntry, description: String) =
        post(entry, description, principal = true)

    private suspend fun post(entry: LedgerEntry, description: String?, principal: Boolean) =
        write { localClock ->
            require(entry.kind.principal == principal)
            val now = localClock.millis()
            if (entry.occurredAtMillis > now) throw LedgerViolation(LedgerError.FUTURE_POSTING)
            val posted = PostedTransaction(entry, description.normalized(), now, now)
            val after = db.ledger().readSnapshot().previewNew(entry, localClock.zone)
            verifyReservations(after, entry)
            dao.insert(posted.toEntity())
            posted
        }

    override suspend fun update(
        original: PostedTransaction,
        entry: LedgerEntry,
        description: String?,
    ): PostedTransaction = write { localClock ->
        if (entry.id != original.entry.id) throw LedgerViolation(LedgerError.ENTRY_CHANGED)
        requireCurrent(original)
        require(entry.kind == original.entry.kind || !entry.kind.principal)
        val memo = description.normalized()
        if (entry == original.entry && memo == original.description) return@write original

        val now = localClock.millis()
        if (entry.occurredAtMillis != original.entry.occurredAtMillis && entry.occurredAtMillis > now) {
            throw LedgerViolation(LedgerError.FUTURE_POSTING)
        }
        if (entry != original.entry && db.wealth().linked(entry.id)) throw LedgerViolation(LedgerError.LINKED)
        val after = db.ledger().readSnapshot().previewEdit(entry, localClock.zone)
        verifyReservations(after, original.entry, entry)
        // Keep versions distinct for two edits in one millisecond or a clock adjustment.
        val updated = original.copy(
            entry = entry,
            description = memo,
            updatedAtMillis = maxOf(now, Math.addExact(original.updatedAtMillis, 1L)),
        )
        check(dao.update(updated.toEntity()) == 1)
        updated
    }

    override suspend fun delete(original: PostedTransaction): UndoDeletion = write {
        requireCurrent(original)
        val entry = original.entry
        val accounts = listOfNotNull(entry.accountId, entry.destinationAccountId).map {
            db.accounts().find(it) ?: throw LedgerViolation(LedgerError.ACCOUNT_MISSING)
        }
        val category = entry.categoryId?.let {
            db.categories().find(it) ?: throw LedgerViolation(LedgerError.CATEGORY_MISSING)
        }
        if (db.wealth().linked(entry.id)) throw LedgerViolation(LedgerError.LINKED)
        check(dao.deleteById(entry.id) == 1)
        // Removing a compensating debit or credit can overflow a previously valid balance.
        verifyReservations(db.ledger().readSnapshot().summary(), entry)

        val consumed = AtomicBoolean()
        UndoDeletion {
            if (!consumed.compareAndSet(false, true)) throw LedgerViolation(LedgerError.ENTRY_CHANGED)
            write { localClock ->
                // Preserve historical archived references, but refuse any intervening changes.
                if (find(entry.id) != null ||
                    accounts.any { db.accounts().find(it.id) != it } ||
                    (category != null && db.categories().find(category.id) != category)
                ) throw LedgerViolation(LedgerError.ENTRY_CHANGED)

                val restored = original.copy(
                    updatedAtMillis = maxOf(localClock.millis(), Math.addExact(original.updatedAtMillis, 1L)),
                )
                dao.insert(restored.toEntity())
                verifyReservations(db.ledger().readSnapshot().summary(), entry)
                restored
            }
        }
    }

    private suspend fun verifyReservations(after: LedgerSummary, vararg entries: LedgerEntry) {
        val ids = entries.flatMap { listOfNotNull(it.accountId, it.destinationAccountId) }.distinct()
        for (id in ids) db.checkReservation(id, after.balances.getValue(id))
    }

    private suspend fun requireCurrent(original: PostedTransaction) {
        if (find(original.entry.id) != original) throw LedgerViolation(LedgerError.ENTRY_CHANGED)
    }

    private suspend fun <T> write(block: suspend (Clock) -> T): T = try {
        db.withTransaction { block(clock ?: Clock.systemDefaultZone()) }
    } catch (_: ArithmeticException) {
        throw LedgerViolation(LedgerError.OVERFLOW)
    }
}

private fun String?.normalized(): String? {
    val memo = this?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (memo.length > PostedTransaction.DESCRIPTION_LIMIT) {
        throw LedgerViolation(LedgerError.DESCRIPTION_TOO_LONG)
    }
    return memo
}

private fun Flow<List<TransactionEntity>>.toHistory(): Flow<List<PostedTransaction>> =
    map { rows -> rows.map { it.toModel() } }.flowOn(Dispatchers.Default)

internal fun TransactionEntity.toModel() = PostedTransaction(
    entry = LedgerEntry(
        id = id, accountId = accountId, kind = kind, amount = Bdt(amountMinor),
        occurredAtMillis = occurredAtMillis, destinationAccountId = destinationAccountId,
        categoryId = categoryId,
    ),
    description = description,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
)

private fun PostedTransaction.toEntity() = TransactionEntity(
    id = entry.id, accountId = entry.accountId, kind = entry.kind, amountMinor = entry.amount.poisha,
    occurredAtMillis = entry.occurredAtMillis, destinationAccountId = entry.destinationAccountId,
    categoryId = entry.categoryId, description = description,
    createdAtMillis = createdAtMillis, updatedAtMillis = updatedAtMillis,
)
