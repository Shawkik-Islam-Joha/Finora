package com.shawkikjoha.finora.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.shawkikjoha.finora.data.local.entity.BudgetEntity
import com.shawkikjoha.finora.domain.CashFlowRow
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Query("DELETE FROM budgets WHERE id = :id")
    suspend fun delete(id: String): Int

    @Upsert
    suspend fun save(row: BudgetEntity)

    @Query("SELECT * FROM budgets ORDER BY monthDay DESC, id")
    fun observe(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets WHERE id = :id")
    suspend fun find(id: String): BudgetEntity?

    @Query("SELECT * FROM budgets WHERE id = :id")
    fun observeOne(id: String): Flow<BudgetEntity?>

    @Query("""
        SELECT kind, amountMinor, categoryId, accountId FROM transactions
        WHERE occurredAtMillis >= :start AND occurredAtMillis < :end
        AND kind IN ('INCOME', 'EXPENSE')
    """)
    fun cashFlow(start: Long, end: Long): Flow<List<CashFlowRow>>
}
