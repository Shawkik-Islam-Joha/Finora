package com.shawkikjoha.finora.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.shawkikjoha.finora.data.local.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories")
    suspend fun all(): List<CategoryEntity>

    @Insert
    suspend fun insert(row: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteImported(id: String): Int

    @Update
    suspend fun update(row: CategoryEntity): Int

    @Query("UPDATE categories SET isArchived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean): Int

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun find(id: String): CategoryEntity?

    @Query("""
        SELECT * FROM categories
        WHERE :includeArchived OR isArchived = 0
        ORDER BY name COLLATE NOCASE, id
    """)
    fun observe(includeArchived: Boolean = false): Flow<List<CategoryEntity>>
}
