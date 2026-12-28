package com.shawkikjoha.finora.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.domain.LedgerAccount
import com.shawkikjoha.finora.domain.LedgerCategory
import com.shawkikjoha.finora.domain.LedgerEntry
import java.time.LocalDate

/** Read just the columns needed for calculations, including archived references. */
@Dao
@TypeConverters(LedgerReadConverters::class)
interface LedgerDao {
    @Query("""
        SELECT id, type, openedOnEpochDay AS openedOn, openingBalanceMinor AS opening,
               isArchived AS archived, currencyCode
        FROM accounts
    """)
    suspend fun accounts(): List<LedgerAccount>

    @Query("SELECT id, kind, isArchived AS archived FROM categories")
    suspend fun categories(): List<LedgerCategory>

    @Query("""
        SELECT id, accountId, kind, amountMinor AS amount, occurredAtMillis,
               destinationAccountId, categoryId
        FROM transactions
    """)
    suspend fun entries(): List<LedgerEntry>
}

class LedgerReadConverters {
    @TypeConverter
    fun amount(poisha: Long): Bdt = Bdt(poisha)

    @TypeConverter
    fun date(epochDay: Long): LocalDate = LocalDate.ofEpochDay(epochDay)
}
