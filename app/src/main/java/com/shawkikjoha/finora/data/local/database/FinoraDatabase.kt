package com.shawkikjoha.finora.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.AutoMigration
import com.shawkikjoha.finora.data.local.dao.WealthDao
import com.shawkikjoha.finora.data.local.entity.*
import androidx.room.Room
import androidx.room.RoomDatabase
import com.shawkikjoha.finora.data.local.dao.AccountDao
import com.shawkikjoha.finora.data.local.dao.CategoryDao
import com.shawkikjoha.finora.data.local.dao.LedgerDao
import com.shawkikjoha.finora.data.local.dao.TransactionDao

@Database(
    entities = [
        AccountEntity::class, CategoryEntity::class, TransactionEntity::class,
        WealthEventEntity::class, WealthLinkEntity::class, GoalEntity::class, AllocationEntity::class,
        DepositPlanEntity::class, InstallmentEntity::class, DepositPaymentEntity::class,
        DepositTermsEntity::class, DepositActionEntity::class,
        LoanTermsEntity::class, LoanDueEntity::class, LoanReceiptEntity::class,
        InvestmentEntity::class, MetalEntity::class, MetalPriceEntity::class,
        HoldingEntity::class, AssetMovementEntity::class, ValuationEntity::class,
        CounterpartyEntity::class, LoanEntity::class, RepaymentEntity::class,
        BudgetEntity::class, CategoryLimitEntity::class,
    ],
    version = 10,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10)],
    exportSchema = true,
)
abstract class FinoraDatabase : RoomDatabase() {
    abstract fun budgets(): com.shawkikjoha.finora.data.local.dao.BudgetDao
    abstract fun accounts(): AccountDao
    abstract fun categories(): CategoryDao
    abstract fun transactions(): TransactionDao
    abstract fun ledger(): LedgerDao
    abstract fun debts(): com.shawkikjoha.finora.data.local.dao.DebtDao
    abstract fun deposits(): com.shawkikjoha.finora.data.local.dao.DepositDao
    abstract fun wealth(): WealthDao

    companion object {
        fun open(context: Context, name: String = "finora.db"): FinoraDatabase =
            Room.databaseBuilder(context.applicationContext, FinoraDatabase::class.java, name)
                .build()
    }
}
