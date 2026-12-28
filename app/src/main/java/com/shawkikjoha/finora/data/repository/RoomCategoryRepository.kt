package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.dao.CategoryDao
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.CategoryEntity
import com.shawkikjoha.finora.domain.Category
import com.shawkikjoha.finora.domain.CategoryException
import com.shawkikjoha.finora.domain.CategoryIssue
import com.shawkikjoha.finora.domain.CategoryKind
import com.shawkikjoha.finora.domain.CategoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

class RoomCategoryRepository(private val db: FinoraDatabase) : CategoryRepository {
    private val dao = db.categories()

    override fun observe(): Flow<List<Category>> = flow {
        db.withTransaction { dao.initializedRows() }
        emitAll(dao.observe(includeArchived = true).map { rows -> rows.map { it.toCategory() } })
    }

    override suspend fun save(category: Category, original: Category?) {
        val value = category.normalized()
        db.withTransaction {
            val rows = dao.initializedRows()
            val stored = rows.find { it.id == value.id }?.toCategory()
            if (stored != original || value.archived || original?.archived == true ||
                (original != null && original.kind != value.kind)
            ) throw CategoryException(CategoryIssue.CHANGED)

            if (rows.any { it.id != value.id && it.kind == value.kind &&
                    it.name.trim().equals(value.name, ignoreCase = true) }
            ) throw CategoryException(CategoryIssue.DUPLICATE)

            val row = CategoryEntity(value.id, value.name, value.kind, value.iconKey, value.colorArgb)
            if (original == null) dao.insert(row) else check(dao.update(row) == 1)
        }
    }

    override suspend fun setArchived(original: Category, archived: Boolean) {
        db.withTransaction {
            if (dao.find(original.id)?.toCategory() != original) {
                throw CategoryException(CategoryIssue.CHANGED)
            }
            check(dao.setArchived(original.id, archived) == 1)
        }
    }
}

// Called inside a Room transaction. Archived rows still count, even if all are hidden.
internal suspend fun CategoryDao.initializedRows(): List<CategoryEntity> {
    val existing = all()
    if (existing.isNotEmpty()) return existing
    for (row in starterCategories) insert(row)
    return starterCategories
}

internal fun CategoryEntity.toCategory() = Category(id, name, kind, iconKey, colorArgb, isArchived)

private fun income(id: String, name: String, icon: String) =
    CategoryEntity("income.$id", name, CategoryKind.INCOME, icon)

private fun expense(id: String, name: String, icon: String) =
    CategoryEntity("expense.$id", name, CategoryKind.EXPENSE, icon)

private val starterCategories = listOf(
    income("salary", "Salary", "work"),
    income("freelance", "Freelancing", "work"),
    income("business", "Business", "bank"),
    income("tuition", "Tuition", "book"),
    income("gift", "Gifts", "gift"),
    income("returns", "Interest & returns", "money"),
    income("rent", "Rental income", "home"),
    income("other", "Other income", "tag"),
    expense("food", "Food & dining", "food"),
    expense("travel", "Transportation", "bus"),
    expense("shopping", "Shopping", "bag"),
    expense("housing", "Housing", "home"),
    expense("utilities", "Utilities", "bolt"),
    expense("health", "Healthcare", "health"),
    expense("education", "Education", "book"),
    expense("entertainment", "Entertainment", "play"),
    expense("family", "Family", "heart"),
    expense("donations", "Donations", "gift"),
    expense("fees", "Fees & charges", "bank"),
    expense("other", "Other expenses", "tag"),
)
