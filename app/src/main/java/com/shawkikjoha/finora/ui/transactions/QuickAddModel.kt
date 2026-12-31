package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.backup.editPortable
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject

internal data class QuickTemplate(val name: String = "", val draft: TransactionDraft = TransactionDraft()) {
    fun encode(): String = JSONObject().apply {
        put("id", draft.id)
        put("name", name)
        put("kind", draft.kind.name)
        put("amount", draft.amount)
        put("source", draft.source)
        put("destination", draft.destination)
        put("category", draft.category)
        put("note", draft.description)
    }.toString()

    fun valid(data: FinanceOverview): Boolean {
        fun active(id: String?) = data.accounts.rows.any { it.account.id == id && !it.account.archived }
        if (name.isBlank() || name.length > 60 || !active(draft.source) ||
            (draft.parsedAmount() ?: Bdt.ZERO) <= Bdt.ZERO ||
            draft.description.length > PostedTransaction.DESCRIPTION_LIMIT) return false
        return when (draft.kind) {
            TransactionKind.TRANSFER -> draft.category == null && active(draft.destination) && draft.destination != draft.source
            TransactionKind.EXPENSE, TransactionKind.INCOME -> draft.destination == null &&
                (draft.category == null || data.categories.any {
                    it.id == draft.category && !it.archived && it.kind.name == draft.kind.name
                })
            else -> false
        }
    }

    companion object {
        fun decode(raw: String) = with(JSONObject(raw)) {
            QuickTemplate(getString("name"), TransactionDraft(id = getString("id"),
                kind = TransactionKind.valueOf(getString("kind")), amount = getString("amount"),
                source = optString("source").ifEmpty { null }, destination = optString("destination").ifEmpty { null },
                category = optString("category").ifEmpty { null }, description = getString("note")))
        }
    }
}

internal class QuickNotice(val text: String, val posted: PostedTransaction? = null)
internal class QuickState(val data: FinanceOverview? = null, val templates: List<QuickTemplate> = emptyList(),
                          val failed: Boolean = false)

internal class QuickAddModel(
    private val transactions: TransactionRepository, private val store: DataStore<Preferences>,
) : ViewModel() {
    private val key = stringSetPreferencesKey("quick-add-v1")
    private val retry = MutableStateFlow(0)
    @OptIn(ExperimentalCoroutinesApi::class)
    val state = retry.flatMapLatest {
        combine(store.data.map { it[key].orEmpty() }.distinctUntilChanged(), transactions.observeOverview()) { raw, data ->
            QuickState(data, raw.map(QuickTemplate::decode).sortedBy { it.name.lowercase() })
        }.flowOn(Dispatchers.Default).catch { emit(QuickState(failed = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), QuickState())
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf<QuickNotice?>(null)
    var error by mutableStateOf<Int?>(null)
    var editing by mutableStateOf<QuickTemplate?>(null)
    private var lastPost = -800L
    fun reload() { retry.value++ }

    private fun write(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: LedgerViolation) {
                error = e.reason.message()
            } catch (_: Exception) {
                error = R.string.tx_save_failed
            } finally {
                busy = false
            }
        }
    }

    fun save(template: QuickTemplate, delete: Boolean = false) {
        if (!delete && state.value.data?.let(template::valid) != true) return
        write {
            store.editPortable { p ->
                val retained = p[key].orEmpty().filterNot { JSONObject(it).getString("id") == template.draft.id }.toSet()
                p[key] = if (delete) retained else retained + template.copy(name = template.name.trim()).encode()
            }
            editing = null
        }
    }

    fun post(template: QuickTemplate) {
        val now = SystemClock.elapsedRealtime()
        if (busy || now - lastPost < 800 || template !in state.value.templates ||
            state.value.data?.let(template::valid) != true) return
        lastPost = now
        val d = template.draft
        write {
            val posted = transactions.create(LedgerEntry(UUID.randomUUID().toString(), requireNotNull(d.source),
                d.kind, requireNotNull(d.parsedAmount()), System.currentTimeMillis(), d.destination, d.category),
                d.description)
            notice = QuickNotice("Recorded " + template.name, posted)
        }
    }

    fun undo(posted: PostedTransaction) = write {
        transactions.delete(posted)
        notice = QuickNotice("Entry undone")
    }
}
