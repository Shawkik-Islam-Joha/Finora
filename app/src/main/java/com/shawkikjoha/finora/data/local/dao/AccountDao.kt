package com.shawkikjoha.finora.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.shawkikjoha.finora.data.local.entity.AccountEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Insert
    suspend fun insert(row: AccountEntity)

    @Update
    suspend fun update(row: AccountEntity): Int

    @Query("UPDATE accounts SET isArchived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean): Int

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun find(id: String): AccountEntity?

    @Query("SELECT * FROM accounts ORDER BY name COLLATE NOCASE, id")
    suspend fun all(): List<AccountEntity>

    @Query("""
        SELECT MIN(occurredAtMillis) FROM transactions
        WHERE accountId = :id OR destinationAccountId = :id
    """)
    suspend fun firstPostingMillis(id: String): Long?

    @Query("""
        SELECT * FROM accounts
        WHERE :includeArchived OR isArchived = 0
        ORDER BY name COLLATE NOCASE, id
    """)
    fun observe(includeArchived: Boolean = false): Flow<List<AccountEntity>>
}
