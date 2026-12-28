package com.shawkikjoha.finora.domain

import kotlinx.coroutines.flow.Flow

data class Category(
    val id: String,
    val name: String,
    val kind: CategoryKind,
    val iconKey: String? = null,
    val colorArgb: Int? = null,
    val archived: Boolean = false,
) {
    fun normalized(): Category {
        val label = name.trim()
        if (label.isEmpty() || label.length > NAME_LIMIT || label.any { it.isISOControl() }) {
            throw CategoryException(CategoryIssue.NAME)
        }
        return copy(name = label)
    }

    companion object {
        const val NAME_LIMIT = 60
    }
}

enum class CategoryIssue { NAME, DUPLICATE, CHANGED, STORAGE }

class CategoryException(val issue: CategoryIssue) : IllegalArgumentException(issue.name)

interface CategoryRepository {
    /** Includes archived categories for history and restoration. */
    fun observe(): Flow<List<Category>>
    suspend fun save(category: Category, original: Category? = null)
    suspend fun setArchived(original: Category, archived: Boolean)
}
