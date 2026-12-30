package com.shawkikjoha.finora.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY occurredAtMillis DESC, id DESC")
    suspend fun analyticsEntries(): List<TransactionEntity>

    @Insert
    suspend fun insert(row: TransactionEntity)

    @Update
    suspend fun update(row: TransactionEntity): Int

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun find(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions ORDER BY occurredAtMillis DESC, id DESC LIMIT :size")
    suspend fun firstPage(size: Int): List<TransactionEntity>

    @Query("""
        SELECT * FROM transactions
        WHERE occurredAtMillis <= :time AND (occurredAtMillis < :time OR id < :id)
        ORDER BY occurredAtMillis DESC, id DESC LIMIT :size
    """)
    suspend fun nextPage(time: Long, id: String, size: Int): List<TransactionEntity>

    @Query("SELECT * FROM transactions ORDER BY occurredAtMillis DESC, id DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions
        WHERE accountId = :accountId OR destinationAccountId = :accountId
        ORDER BY occurredAtMillis DESC, id DESC
    """)
    fun observeForAccount(accountId: String): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions
        WHERE occurredAtMillis >= :fromInclusive AND occurredAtMillis < :untilExclusive
        ORDER BY occurredAtMillis DESC, id DESC
    """)
    fun observeBetween(fromInclusive: Long, untilExclusive: Long): Flow<List<TransactionEntity>>
}
