package com.shawkikjoha.finora.ui.categories

import androidx.lifecycle.ViewModel
import com.shawkikjoha.finora.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import androidx.lifecycle.viewModelScope
import com.shawkikjoha.finora.domain.Category
import com.shawkikjoha.finora.domain.CategoryException
import com.shawkikjoha.finora.domain.CategoryIssue
import com.shawkikjoha.finora.domain.CategoryKind
import com.shawkikjoha.finora.domain.CategoryRepository
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface CategoryAction {
    data class Edit(val original: Category?, val draft: Category) : CategoryAction
    data class Archive(val category: Category) : CategoryAction
}

internal data class CategoriesState(
    val rows: List<Category>? = null,
    val loadFailed: Boolean = false,
    val kind: CategoryKind = CategoryKind.EXPENSE,
    val archived: Boolean = false,
    val action: CategoryAction? = null,
    val reveal: Category? = null,
    val saving: Boolean = false,
    val issue: CategoryIssue? = null,
)

internal class CategoriesViewModel(private val repository: CategoryRepository) : ViewModel() {
    private val current = MutableStateFlow(CategoriesState())
    val state = current.asStateFlow()
    private val messages = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val feedback = messages.asSharedFlow()
    private var loading: Job? = null

    init { load() }

    fun load() {
        loading?.cancel()
        current.update { it.copy(loadFailed = false) }
        loading = viewModelScope.launch {
            try {
                repository.observe().collect { rows -> current.update { it.copy(rows = rows) } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.update { it.copy(loadFailed = true, rows = null) }
            }
        }
    }

    fun select(kind: CategoryKind) = current.update { it.copy(kind = kind, reveal = null) }
    fun toggleArchived() = current.update { it.copy(archived = !it.archived, reveal = null) }

    fun revealed(category: Category) = current.update {
        if (it.reveal == category) it.copy(reveal = null) else it
    }

    fun edit(original: Category?) {
        val draft = original ?: Category(UUID.randomUUID().toString(), "", current.value.kind)
        show(CategoryAction.Edit(original, draft))
    }

    fun change(draft: Category) {
        val editor = current.value.action as? CategoryAction.Edit ?: return
        show(editor.copy(draft = draft))
    }

    fun show(action: CategoryAction?) {
        if (!current.value.saving) current.update { it.copy(action = action, issue = null) }
    }

    fun submit() {
        val action = current.value.action ?: return
        if (current.value.saving) return
        current.update { it.copy(saving = true, issue = null) }
        viewModelScope.launch {
            try {
                when (action) {
                    is CategoryAction.Edit -> repository.save(action.draft, action.original)
                    is CategoryAction.Archive -> repository.setArchived(action.category, !action.category.archived)
                }
                val saved = (action as? CategoryAction.Edit)?.draft?.normalized()
                current.update { it.copy(saving = false, action = null, reveal = saved) }
                messages.tryEmit(when (action) {
                    is CategoryAction.Edit -> R.string.category_saved
                    is CategoryAction.Archive -> if (action.category.archived) R.string.category_restored
                        else R.string.category_archived
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val issue = (failure as? CategoryException)?.issue ?: CategoryIssue.STORAGE
                current.update { it.copy(saving = false, issue = issue) }
            }
        }
    }
}
