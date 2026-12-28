package com.shawkikjoha.finora.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.shawkikjoha.finora.data.local.dao.AccountDao
import com.shawkikjoha.finora.data.local.dao.CategoryDao
import com.shawkikjoha.finora.data.local.dao.LedgerDao
import com.shawkikjoha.finora.data.local.dao.TransactionDao
import com.shawkikjoha.finora.data.local.entity.AccountEntity
import com.shawkikjoha.finora.data.local.entity.CategoryEntity
import com.shawkikjoha.finora.data.local.entity.TransactionEntity

@Database(
    entities = [AccountEntity::class, CategoryEntity::class, TransactionEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class FinoraDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao
    abstract fun categories(): CategoryDao
    abstract fun transactions(): TransactionDao
    abstract fun ledger(): LedgerDao

    companion object {
        fun open(context: Context, name: String = "finora.db"): FinoraDatabase =
            Room.databaseBuilder(context.applicationContext, FinoraDatabase::class.java, name)
                // V1 is the first schema. Register future migrations here and fail closed
                // if a migration is missing. Never recreate a user's ledger on upgrade.
                .build()
    }
}
