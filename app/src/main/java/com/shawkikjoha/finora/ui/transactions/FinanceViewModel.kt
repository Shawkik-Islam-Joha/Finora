package com.shawkikjoha.finora.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class TransactionNotice(val message: Int, val undo: UndoDeletion? = null)

internal data class FinanceState(
    val selected: PostedTransaction? = null,
    val notice: TransactionNotice? = null,
    val overview: FinanceOverview? = null,
    val loadFailed: Boolean = false,
    val draft: TransactionDraft? = null,
    val initial: TransactionDraft? = null,
    val error: Int? = null,
    val saving: Boolean = false,
    val saved: PostedTransaction? = null,
) {
    val editing: PostedTransaction? get() = selected?.takeIf { it.entry.id == draft?.id }
}

internal class FinanceViewModel(private val repository: TransactionRepository) : ViewModel() {
    private val current = MutableStateFlow(FinanceState())
    val state = current.asStateFlow()
    private var loading: Job? = null

    init { load() }

    fun load() {
        loading?.cancel()
        current.update { it.copy(loadFailed = false) }
        loading = viewModelScope.launch {
            try {
                repository.observeOverview().collect { data -> current.update { it.copy(overview = data) } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.update { it.copy(loadFailed = true) }
            }
        }
    }

    fun open(posted: PostedTransaction) {
        val state = current.value
        if (state.saving || state.draft != null || state.selected != null) return
        current.update { it.copy(selected = posted, error = null, notice = null) }
    }

    fun start() {
        val rows = current.value.overview?.accounts?.rows ?: return
        val active = rows.filterNot { it.account.archived }
        if (active.isEmpty() || current.value.selected != null) return
        begin(TransactionDraft(source = active.singleOrNull()?.account?.id))
    }

    fun edit(duplicate: Boolean) {
        val posted = current.value.selected ?: return
        begin(TransactionDraft.from(posted, duplicate, ZonedDateTime.now()))
    }

    private fun begin(draft: TransactionDraft) {
        if (current.value.saving || current.value.draft != null) return
        current.update { it.copy(draft = draft, initial = draft, saved = null, notice = null, error = null) }
    }

    fun change(edit: (TransactionDraft) -> TransactionDraft) {
        current.update { if (it.saving) it else it.copy(draft = it.draft?.let(edit), error = null) }
    }

    fun dismiss() {
        if (current.value.saving) return
        current.update {
            it.copy(selected = if (it.draft != null) it.selected else null, draft = null, initial = null, error = null)
        }
    }

    fun acknowledged() = current.update { it.copy(saved = null) }

    fun clear(notice: TransactionNotice) = current.update {
        if (it.notice === notice) it.copy(notice = null) else it
    }

    fun submit() {
        val state = current.value
        val draft = state.draft ?: return
        write(R.string.tx_save_failed) {
            if (draft.description.length > PostedTransaction.DESCRIPTION_LIMIT) {
                throw LedgerViolation(LedgerError.DESCRIPTION_TOO_LONG)
            }
            val original = state.editing
            val entry = draft.entry(ZonedDateTime.now(), original?.entry?.occurredAtMillis)
            val saved = if (original == null) repository.create(entry, draft.description)
                else repository.update(original, entry, draft.description)
            finish(saved, TransactionNotice(R.string.tx_saved))
        }
    }

    fun delete() {
        val original = current.value.selected ?: return
        if (current.value.draft != null) return
        write(R.string.tx_delete_failed) {
            val notice = TransactionNotice(R.string.tx_deleted, repository.delete(original))
            finish(null, notice)
            viewModelScope.launch {
                delay(10_000L)
                clear(notice)
            }
        }
    }

    fun undo(notice: TransactionNotice) {
        val action = notice.undo ?: return
        if (current.value.notice !== notice) return
        write(R.string.tx_restore_failed) {
            finish(action.restore(), TransactionNotice(R.string.tx_restored))
        }
    }

    private fun finish(saved: PostedTransaction?, notice: TransactionNotice) {
        current.update {
            it.copy(selected = null, draft = null, initial = null, saving = false, saved = saved, notice = notice)
        }
    }

    private fun write(fallback: Int, operation: suspend () -> Unit) {
        if (current.value.saving || current.value.loadFailed) return
        current.update { it.copy(saving = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val message = (failure as? LedgerViolation)?.reason?.message() ?: fallback
                current.update {
                    if (it.draft == null && it.selected == null) {
                        it.copy(saving = false, notice = TransactionNotice(fallback))
                    } else it.copy(saving = false, error = message)
                }
            }
        }
    }
}

private fun LedgerError.message(): Int = when (this) {
    LedgerError.ENTRY_CHANGED -> R.string.tx_conflict
    LedgerError.NON_POSITIVE_AMOUNT -> R.string.tx_amount_error
    LedgerError.ACCOUNT_MISSING, LedgerError.ACCOUNT_ARCHIVED -> R.string.tx_account_error
    LedgerError.BEFORE_OPENING -> R.string.tx_opening_error
    LedgerError.DESTINATION_REQUIRED, LedgerError.SAME_ACCOUNT -> R.string.tx_destination_error
    LedgerError.CATEGORY_MISSING, LedgerError.CATEGORY_ARCHIVED,
    LedgerError.CATEGORY_KIND_MISMATCH -> R.string.tx_category_error
    LedgerError.FUTURE_POSTING -> R.string.tx_future_error
    LedgerError.DESCRIPTION_TOO_LONG -> R.string.invalid_notes
    LedgerError.DUPLICATE_ID -> R.string.tx_duplicate
    LedgerError.OVERFLOW -> R.string.balance_overflow
    else -> R.string.tx_save_failed
}
