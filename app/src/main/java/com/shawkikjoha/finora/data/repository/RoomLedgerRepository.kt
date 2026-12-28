package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.domain.LedgerRepository
import com.shawkikjoha.finora.domain.LedgerSnapshot

class RoomLedgerRepository(private val database: FinoraDatabase) : LedgerRepository {
    override suspend fun snapshot(): LedgerSnapshot = database.withTransaction {
        val dao = database.ledger()
        LedgerSnapshot(dao.accounts(), dao.categories(), dao.entries())
    }
}
