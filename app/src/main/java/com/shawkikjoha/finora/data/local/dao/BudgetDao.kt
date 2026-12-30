package com.shawkikjoha.finora.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Transaction
import com.shawkikjoha.finora.data.local.entity.CategoryLimitEntity
import com.shawkikjoha.finora.data.local.entity.BudgetWithLimits
import androidx.room.Query
import androidx.room.Upsert
import com.shawkikjoha.finora.data.local.entity.BudgetEntity
import com.shawkikjoha.finora.domain.CashFlowRow
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Query("DELETE FROM budgets WHERE id = :id")
    suspend fun delete(id: String): Int

    @Query("DELETE FROM category_limits WHERE budgetId = :id")
    suspend fun clearLimits(id: String)

    @Insert
    suspend fun insertLimits(rows: List<CategoryLimitEntity>)

    @Upsert
    suspend fun save(row: BudgetEntity)

    @Transaction
    @Query("SELECT * FROM budgets ORDER BY monthDay DESC, id")
    fun observe(): Flow<List<BudgetWithLimits>>

    @Transaction
    @Query("SELECT * FROM budgets WHERE id = :id")
    suspend fun find(id: String): BudgetWithLimits?

    @Transaction
    @Query("SELECT * FROM budgets WHERE id = :id")
    fun observeOne(id: String): Flow<BudgetWithLimits?>

    @Query("""
        SELECT kind, amountMinor, categoryId, accountId, occurredAtMillis FROM transactions
        WHERE occurredAtMillis >= :start AND occurredAtMillis < :end
        AND kind IN ('INCOME', 'EXPENSE')
        ORDER BY occurredAtMillis, id
    """)
    fun cashFlow(start: Long, end: Long): Flow<List<CashFlowRow>>
}
