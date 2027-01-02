package com.shawkikjoha.finora

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.shawkikjoha.finora.ui.home.homeStore
import com.shawkikjoha.finora.ui.accounts.savingsStore
import android.app.Application
import com.shawkikjoha.finora.updates.updateDir
import com.shawkikjoha.finora.updates.restoreUpdateSchedule
import com.shawkikjoha.finora.backup.*
import kotlinx.coroutines.flow.MutableStateFlow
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
    internal val automatic by lazy { ScheduledBackups(this) }
    internal val reminderAlarms by lazy { com.shawkikjoha.finora.reminders.ReminderAlarms(this) }
    internal val index by lazy { GenerationIndex(noBackupFilesDir) }
    internal val active by lazy { MutableStateFlow(index.read()?.let { Generation(this, it) }) }

    override fun onCreate() {
        super.onCreate()
        updateDir.listFiles()?.forEach { it.delete() }
        clearAbandoned(this, active.value?.id)
        reminderAlarms
        automatic.repairSchedule()
        restoreUpdateSchedule()
    }

    private val original by lazy { Repositories(FinoraDatabase.open(this), homeStore, savingsStore) }
    private val current get() = active.value?.repositories ?: original

    val database get() = current.database
    val budgets get() = current.budgets
    val ledger get() = current.ledger
    val debts get() = current.debts
    val investments get() = current.investments
    val metals get() = current.metals
    val deposits get() = current.deposits
    val goals get() = current.goals
    val wealth get() = current.wealth
    val accounts get() = current.accounts
    val categories get() = current.categories
    val transactions get() = current.transactions
}

internal class Repositories(val database: FinoraDatabase, home: DataStore<Preferences>, savings: DataStore<Preferences>) {
    val budgets: com.shawkikjoha.finora.domain.BudgetRepository by lazy { com.shawkikjoha.finora.data.repository.RoomBudgetRepository(database) }
    val ledger: LedgerRepository by lazy { RoomLedgerRepository(database) }
    val debts by lazy { com.shawkikjoha.finora.data.repository.RoomDebtRepository(database) }
    val investments by lazy { com.shawkikjoha.finora.data.repository.RoomInvestmentRepository(database) }
    val metals by lazy { com.shawkikjoha.finora.data.repository.RoomMetalRepository(database) }
    val deposits by lazy { com.shawkikjoha.finora.data.repository.RoomDepositRepository(database) }
    val goals by lazy { com.shawkikjoha.finora.data.repository.RoomGoalRepository(database) }
    val wealth by lazy { RoomWealthRepository(database) }
    val accounts: AccountRepository by lazy { RoomAccountRepository(database, home = home, savings = savings) }
    val categories: CategoryRepository by lazy { RoomCategoryRepository(database) }
    val transactions: TransactionRepository by lazy { RoomTransactionRepository(database) }
}
