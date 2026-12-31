package com.shawkikjoha.finora.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.Account
import com.shawkikjoha.finora.domain.AccountException
import com.shawkikjoha.finora.domain.AccountIssue
import com.shawkikjoha.finora.domain.AccountOverview
import com.shawkikjoha.finora.domain.AccountRepository
import com.shawkikjoha.finora.domain.AccountType
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.ui.transactions.HistoryControls
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class AccountDraft(
    val original: Account?,
    val id: String = original?.id ?: UUID.randomUUID().toString(),
    val name: String = original?.name.orEmpty(),
    val type: AccountType = original?.type ?: AccountType.CASH,
    val amount: String = original?.opening?.decimal().orEmpty(),
    val openedOn: LocalDate = original?.openedOn ?: LocalDate.now(),
    val notes: String = original?.notes.orEmpty(),
    val icon: String? = original?.iconKey,
    val color: Int? = original?.colorArgb,
) {
    fun toAccount(): Account {
        val opening = if (amount.isBlank() && original == null) Bdt.ZERO
            else Bdt.parseOrNull(amount) ?: throw AccountException(AccountIssue.AMOUNT)
        return Account(id, name, type, openedOn, opening, notes, icon, color)
    }
}

internal data class AccountsState(
    val overview: AccountOverview? = null,
    val loadFailed: Boolean = false,
    val archived: Boolean = false,
    val options: AccountOptions = AccountOptions(),
    val detailsId: String? = null,
    val editor: AccountDraft? = null,
    val pendingArchive: Account? = null,
    val pendingDelete: Account? = null,
    val checking: Boolean = false,
    val saving: Boolean = false,
    val issue: AccountIssue? = null,
)

internal class AccountsViewModel(private val repository: AccountRepository) : ViewModel() {
    private val current = MutableStateFlow(AccountsState())
    val state = current.asStateFlow()
    private val messages = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val feedback = messages.asSharedFlow()
    private var loading: Job? = null
    val history = HistoryControls()

    init { load() }

    fun load() {
        loading?.cancel()
        current.update { it.copy(loadFailed = false) }
        loading = viewModelScope.launch {
            try {
                repository.observe().collect { data ->
                    current.update { it.copy(overview = data) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.update { it.copy(loadFailed = true, overview = null) }
            }
        }
    }

    fun showArchived(value: Boolean) = current.update { it.copy(archived = value) }

    fun organize(options: AccountOptions) = current.update { it.copy(options = options) }

    fun open(account: Account) {
        history.reset()
        current.update { it.copy(detailsId = account.id) }
    }

    fun close() = current.update { it.copy(detailsId = null) }

    fun edit(account: Account?) {
        if (current.value.saving || account?.archived == true) return
        current.update { it.copy(editor = AccountDraft(account), issue = null) }
    }

    fun change(draft: AccountDraft) {
        if (!current.value.saving) current.update { it.copy(editor = draft, issue = null) }
    }

    fun confirmArchive(account: Account) = current.update {
        it.copy(pendingArchive = account, issue = null)
    }

    fun confirmDelete(account: Account) {
        if (current.value.saving) return
        current.update { it.copy(pendingDelete = account, checking = true, issue = null) }
        viewModelScope.launch {
            val issue = try {
                repository.checkDeletion(account)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                (e as? AccountException)?.issue ?: AccountIssue.STORAGE
            }
            current.update { if (it.pendingDelete == account) it.copy(checking = false, issue = issue) else it }
        }
    }

    fun dismiss() {
        if (!current.value.saving) current.update {
            it.copy(editor = null, pendingArchive = null, pendingDelete = null, checking = false, issue = null)
        }
    }

    fun submit() {
        val state = current.value
        if (state.saving) return
        val deleting = state.pendingDelete != null
        if (deleting && (state.checking || state.issue != null)) return
        val target = state.pendingDelete ?: state.pendingArchive
        val draft = state.editor
        if (target == null && draft == null) return
        current.update { it.copy(saving = true, issue = null) }
        viewModelScope.launch {
            try {
                if (deleting) {
                    repository.delete(requireNotNull(target))
                } else if (target != null) {
                    repository.setArchived(target, !target.archived)
                } else {
                    val form = requireNotNull(draft)
                    repository.save(form.toAccount(), form.original)
                }
                current.update {
                    it.copy(saving = false, editor = null, pendingArchive = null, pendingDelete = null, archived = deleting && state.archived,
                        detailsId = if (target == null) it.detailsId else null)
                }
                messages.tryEmit(when {
                    deleting -> R.string.account_deleted
                    target == null -> R.string.account_saved
                    target.archived -> R.string.account_restored
                    else -> R.string.account_archived
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val issue = (failure as? AccountException)?.issue ?: AccountIssue.STORAGE
                current.update { it.copy(saving = false, issue = issue) }
            }
        }
    }
}
