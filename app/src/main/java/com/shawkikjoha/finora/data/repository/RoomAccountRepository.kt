package com.shawkikjoha.finora.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.shawkikjoha.finora.backup.preferenceGate
import com.shawkikjoha.finora.ui.transactions.QuickTemplate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.AccountEntity
import com.shawkikjoha.finora.domain.Account
import com.shawkikjoha.finora.domain.AccountBalance
import com.shawkikjoha.finora.domain.AccountException
import com.shawkikjoha.finora.domain.AccountIssue
import com.shawkikjoha.finora.domain.AccountOverview
import com.shawkikjoha.finora.domain.AccountRepository
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.domain.LedgerAccount
import com.shawkikjoha.finora.domain.LedgerCategory
import com.shawkikjoha.finora.domain.LedgerEntry
import com.shawkikjoha.finora.domain.AccountType
import com.shawkikjoha.finora.domain.LedgerViolation
import com.shawkikjoha.finora.domain.LedgerSnapshot
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class RoomAccountRepository(
    private val db: FinoraDatabase,
    private val clock: Clock? = null,
    private val home: DataStore<Preferences>? = null,
    private val savings: DataStore<Preferences>? = null,
) : AccountRepository {
    private val dao = db.accounts()

    override fun observe(): Flow<AccountOverview> =
        db.invalidationTracker.createFlow("accounts", "transactions", "categories")
            .conflate()
            .map { db.withTransaction { overview() } }
            .flowOn(Dispatchers.Default)

    private suspend fun overview(): AccountOverview {
        val accounts = dao.all().map { it.toModel() }
        return accounts.overview(db.ledger().categories(), db.ledger().entries())
    }

    override suspend fun save(account: Account, original: Account?) {
        val localClock = clock ?: Clock.systemDefaultZone()
        val candidate = account.normalized(LocalDate.now(localClock))
        db.withTransaction {
            if (candidate.id.isBlank() || original?.let { it.id != candidate.id } == true ||
                candidate.archived || original?.archived == true ||
                dao.find(candidate.id)?.toModel() != original
            ) throw AccountException(AccountIssue.CHANGED)

            if (dao.all().any { it.id != candidate.id && it.name.trim().equals(candidate.name, true) }) {
                throw AccountException(AccountIssue.DUPLICATE_NAME)
            }
            if (original == null) {
                dao.insert(candidate.toEntity())
            } else {
                if (db.deposits().active(candidate.id) && (original.type != candidate.type || original.openedOn != candidate.openedOn || original.opening != candidate.opening)) throw AccountException(AccountIssue.RESERVED)
                if (original.openedOn != candidate.openedOn) {
                    val first = dao.firstPostingMillis(candidate.id)
                    if (first != null && candidate.openedOn > Instant.ofEpochMilli(first)
                            .atZone(localClock.zone).toLocalDate()
                    ) throw AccountException(AccountIssue.AFTER_POSTING)
                }
                dao.update(candidate.toEntity())
            }
            verifyTotals(candidate.id)
        }
    }

    private suspend fun ensureUnused(original: Account) {
        val id = original.id
        if (dao.find(id)?.toModel() != original) throw AccountException(AccountIssue.CHANGED)
        if (dao.linked(id)) throw AccountException(AccountIssue.LINKED)
        val templates = home?.data?.first()?.get(stringSetPreferencesKey("quick-add-v1")).orEmpty()
        if (templates.any { raw ->
                val draft = QuickTemplate.decode(raw).draft
                draft.source == id || draft.destination == id
            }) throw AccountException(AccountIssue.TEMPLATE)
    }

    override suspend fun checkDeletion(original: Account) {
        db.withTransaction { ensureUnused(original) }
    }

    override suspend fun delete(original: Account) {
        // Use the backup lock order. Recheck under both locks after the confirmation hold.
        db.withTransaction {
            preferenceGate.withLock {
                ensureUnused(original)
                if (dao.delete(original.id) != 1) throw AccountException(AccountIssue.CHANGED)
                try {
                    overview()
                } catch (_: ArithmeticException) {
                    throw AccountException(AccountIssue.OVERFLOW)
                }
                savings?.edit { prefs ->
                    val id = original.id
                    prefs.remove(stringPreferencesKey("digits:$id"))
                    prefs.remove(stringPreferencesKey("nickname:$id"))
                    prefs.remove(stringPreferencesKey("institution:$id"))
                    prefs.remove(stringPreferencesKey("rate:$id"))
                }
            }
        }
    }

    override suspend fun setArchived(original: Account, archived: Boolean) {
        db.withTransaction {
            if (dao.find(original.id)?.toModel() != original) throw AccountException(AccountIssue.CHANGED)
            dao.setArchived(original.id, archived)
            verifyTotals(original.id)
        }
    }

    // Roll back the write if the new account or any aggregate would overflow.
    private suspend fun verifyTotals(id: String) {
        try {
            val row = overview().rows.first { it.account.id == id }
            val reserved = RoomWealthRepository(db).reserved(id)
            if (reserved > Bdt.ZERO && (row.account.archived || row.account.type != AccountType.SAVINGS ||
                    row.balance < reserved)) throw AccountException(AccountIssue.RESERVED)
            db.checkPrincipal(id, row.balance)
            if (db.deposits().active(id) && row.account.archived) {
                throw AccountException(AccountIssue.RESERVED)
            }
        } catch (_: LedgerViolation) {
            throw AccountException(AccountIssue.RESERVED)
        } catch (_: ArithmeticException) {
            throw AccountException(AccountIssue.OVERFLOW)
        }
    }
}

internal fun List<Account>.overview(categories: List<LedgerCategory>, entries: List<LedgerEntry>): AccountOverview {
    val summary = LedgerSnapshot(
        map { LedgerAccount(it.id, it.type, it.openedOn, it.opening, it.archived) },
        categories, entries,
    ).summary()
    return AccountOverview(map { AccountBalance(it, summary.balances.getValue(it.id)) }, summary)
}

internal fun AccountEntity.toModel() = Account(
    id = id, name = name, type = type, openedOn = LocalDate.ofEpochDay(openedOnEpochDay),
    opening = Bdt(openingBalanceMinor), notes = notes, iconKey = iconKey,
    colorArgb = colorArgb, archived = isArchived,
)

private fun Account.toEntity() = AccountEntity(
    id = id, name = name, type = type, openedOnEpochDay = openedOn.toEpochDay(),
    openingBalanceMinor = opening.poisha, notes = notes, iconKey = iconKey,
    colorArgb = colorArgb, isArchived = archived,
)
