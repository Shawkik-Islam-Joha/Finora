package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.dao.LedgerDao
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.domain.LedgerRepository
import com.shawkikjoha.finora.domain.LedgerSnapshot

class RoomLedgerRepository(private val database: FinoraDatabase) : LedgerRepository {
    override suspend fun snapshot(): LedgerSnapshot = database.withTransaction {
        database.ledger().readSnapshot()
    }
}

/** Caller must hold a Room transaction across these three reads. */
internal suspend fun LedgerDao.readSnapshot() = LedgerSnapshot(accounts(), categories(), entries())
