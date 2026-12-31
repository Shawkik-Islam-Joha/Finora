package com.shawkikjoha.finora.domain

import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

data class Account(
    val id: String,
    val name: String,
    val type: AccountType,
    val openedOn: LocalDate,
    val opening: Bdt = Bdt.ZERO,
    val notes: String? = null,
    val iconKey: String? = null,
    val colorArgb: Int? = null,
    val archived: Boolean = false,
) {
    fun normalized(today: LocalDate): Account {
        val label = name.trim()
        val memo = notes?.trim()?.takeIf { it.isNotEmpty() }
        if (label.isBlank() || label.length > NAME_LIMIT || label.any { it.isISOControl() }) {
            throw AccountException(AccountIssue.NAME)
        }
        if ((memo?.length ?: 0) > NOTES_LIMIT) throw AccountException(AccountIssue.NOTES)
        if (openedOn > today) throw AccountException(AccountIssue.FUTURE_DATE)
        return copy(name = label, notes = memo)
    }

    companion object {
        const val NAME_LIMIT = 60
        const val NOTES_LIMIT = 500
    }
}

data class AccountBalance(val account: Account, val balance: Bdt)

data class AccountOverview(val rows: List<AccountBalance>, val summary: LedgerSummary)

enum class AccountIssue {
    NAME, NOTES, AMOUNT, FUTURE_DATE, AFTER_POSTING, DUPLICATE_NAME, CHANGED, LINKED, TEMPLATE, RESERVED, OVERFLOW, STORAGE
}

class AccountException(val issue: AccountIssue) : IllegalArgumentException(issue.name)

interface AccountRepository {
    fun observe(): Flow<AccountOverview>

    /** A null original creates an account. Updates require an unchanged original. */
    suspend fun save(account: Account, original: Account? = null)
    suspend fun checkDeletion(original: Account)
    suspend fun delete(original: Account)
    suspend fun setArchived(original: Account, archived: Boolean)
}
