package com.shawkikjoha.finora.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class TransactionDraft(
    val id: String = UUID.randomUUID().toString(),
    val kind: TransactionKind = TransactionKind.EXPENSE,
    val amount: String = "",
    val source: String? = null,
    val destination: String? = null,
    val category: String? = null,
    val date: LocalDate = LocalDate.now(),
    val description: String = "",
) {
    fun selectKind(value: TransactionKind) =
        if (kind == value) this else copy(kind = value, category = null, destination = null)

    fun selectSource(value: String) = copy(source = value, destination = destination?.takeUnless { it == value })

    fun entry(now: ZonedDateTime): LedgerEntry {
        val money = Bdt.parseOrNull(amount) ?: throw LedgerViolation(LedgerError.NON_POSITIVE_AMOUNT)
        if (money <= Bdt.ZERO) throw LedgerViolation(LedgerError.NON_POSITIVE_AMOUNT)
        if (date > now.toLocalDate()) throw LedgerViolation(LedgerError.FUTURE_POSTING)
        val instant = now.with(date)
        if (instant.toLocalDate() != date) throw LedgerViolation(LedgerError.FUTURE_POSTING)
        return LedgerEntry(
            id, source ?: throw LedgerViolation(LedgerError.ACCOUNT_MISSING), kind, money,
            instant.toInstant().toEpochMilli(), destination, category,
        )
    }
}

internal data class FinanceState(
    val overview: FinanceOverview? = null,
    val loadFailed: Boolean = false,
    val draft: TransactionDraft? = null,
    val initial: TransactionDraft? = null,
    val error: Int? = null,
    val saving: Boolean = false,
    val savedId: String? = null,
)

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

    fun start() {
        val rows = current.value.overview?.accounts?.rows ?: return
        val active = rows.filterNot { it.account.archived }
        if (active.isEmpty() || current.value.draft != null) return
        val draft = TransactionDraft(source = active.singleOrNull()?.account?.id)
        current.update { it.copy(draft = draft, initial = draft, savedId = null, error = null) }
    }

    fun change(edit: (TransactionDraft) -> TransactionDraft) {
        current.update { if (it.saving) it else it.copy(draft = it.draft?.let(edit), error = null) }
    }

    fun dismiss() {
        if (!current.value.saving) current.update { it.copy(draft = null, initial = null, error = null) }
    }

    fun acknowledged() = current.update { it.copy(savedId = null) }

    fun submit() {
        val draft = current.value.draft ?: return
        if (current.value.saving || current.value.loadFailed) return
        current.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                repository.create(draft.entry(ZonedDateTime.now()), draft.description)
                current.update { it.copy(draft = null, initial = null, saving = false, savedId = draft.id) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val message = (failure as? LedgerViolation)?.reason?.message() ?: R.string.tx_save_failed
                current.update { it.copy(saving = false, error = message) }
            }
        }
    }
}

private fun LedgerError.message(): Int = when (this) {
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
