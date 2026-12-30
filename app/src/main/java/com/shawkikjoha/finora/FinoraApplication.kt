package com.shawkikjoha.finora

import android.app.Application
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.repository.RoomAccountRepository
import com.shawkikjoha.finora.data.repository.RoomCategoryRepository
import com.shawkikjoha.finora.data.repository.RoomLedgerRepository
import com.shawkikjoha.finora.data.repository.RoomWealthRepository
import com.shawkikjoha.finora.data.repository.RoomTransactionRepository
import com.shawkikjoha.finora.domain.AccountRepository
import com.shawkikjoha.finora.domain.CategoryRepository
import com.shawkikjoha.finora.domain.LedgerRepository
import com.shawkikjoha.finora.domain.TransactionRepository

class FinoraApplication : Application() {
    // One handle per process. No database I/O until a feature uses it.
    val database: FinoraDatabase by lazy { FinoraDatabase.open(this) }
    val budgets: com.shawkikjoha.finora.domain.BudgetRepository by lazy { com.shawkikjoha.finora.data.repository.RoomBudgetRepository(database) }
    val ledger: LedgerRepository by lazy { RoomLedgerRepository(database) }
    val debts by lazy { com.shawkikjoha.finora.data.repository.RoomDebtRepository(database) }
    val investments by lazy { com.shawkikjoha.finora.data.repository.RoomInvestmentRepository(database) }
    val metals by lazy { com.shawkikjoha.finora.data.repository.RoomMetalRepository(database) }
    val deposits by lazy { com.shawkikjoha.finora.data.repository.RoomDepositRepository(database) }
    val goals by lazy { com.shawkikjoha.finora.data.repository.RoomGoalRepository(database) }
    val wealth by lazy { RoomWealthRepository(database) }
    val accounts: AccountRepository by lazy { RoomAccountRepository(database) }
    val categories: CategoryRepository by lazy { RoomCategoryRepository(database) }
    val transactions: TransactionRepository by lazy { RoomTransactionRepository(database) }
}
