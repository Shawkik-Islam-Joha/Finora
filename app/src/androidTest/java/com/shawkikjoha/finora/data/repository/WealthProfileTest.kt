package com.shawkikjoha.finora.data.repository

import android.os.Build
import com.shawkikjoha.finora.profileLog
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.time.LocalDate
import java.util.UUID
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class WealthProfileTest {
    @Test fun profileSyntheticPortfolioAndReprice() {
        if (Build.VERSION.SDK_INT != 35) return
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "profile-" + UUID.randomUUID() + ".db"
        val db = FinoraDatabase.open(context, name)
        try {
            runBlocking(Dispatchers.Default) {
                val today = LocalDate.now()
                val now = System.currentTimeMillis() - 5000
                val accounts = RoomAccountRepository(db)
                val repo = RoomWealthRepository(db)
                val transactions = RoomTransactionRepository(db)
                accounts.save(Account("s", "Savings", AccountType.SAVINGS, today.minusYears(1), Bdt(100000)))
                db.wealth().addGoal(GoalEntity("g", "Travel", 50000))
                val saves = mutableListOf<Long>()
                val contributions = mutableListOf<Long>()
                val refresh = mutableListOf<Long>()
                repeat(6) { i ->
                    val save = measureTimeMillis {
                        transactions.create(LedgerEntry("income$i", "s", TransactionKind.INCOME, Bdt(100), now))
                    }
                    val contribution = measureTimeMillis {
                        repo.allocate(SavingsAllocation("hold$i", "g", "s", Bdt(100)))
                    }
                    val read = measureTimeMillis { repo.dashboard() }
                    if (i > 0) {
                        saves.add(save)
                        contributions.add(contribution)
                        refresh.add(read)
                    }
                }
                // Seed outside measured intervals. Every holding is valued at one taka.
                db.withTransaction {
                    val sql = db.openHelper.writableDatabase
                    sql.execSQL("CREATE TEMP TABLE seq AS WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i<100000) SELECT i FROM n")
                    sql.execSQL("""INSERT INTO transactions(id,accountId,kind,amountMinor,occurredAtMillis,createdAtMillis,updatedAtMillis)
                        SELECT 'e'||i,'s','INCOME',1,$now-i*100000,$now,$now FROM seq""")
                    sql.execSQL("INSERT INTO goals(id,name,targetMinor,archived) SELECT 'g'||i,'Goal '||i,1000,0 FROM seq WHERE i<1000")
                    sql.execSQL("INSERT INTO holdings(id,name,assetClass,unit) SELECT 'h'||i,'Asset '||i,'property','unit' FROM seq WHERE i<=10000")
                    sql.execSQL("INSERT INTO wealth_events(id,kind,occurredAtMillis) SELECT id,'ASSET',$now FROM holdings")
                    sql.execSQL("INSERT INTO asset_movements(eventId,holdingId,action,quantity,amountMinor,feesMinor) SELECT id,id,'OPENING','1',80,0 FROM holdings")
                    sql.execSQL("INSERT INTO valuations(id,holdingId,asOfMillis,unitPriceMinor) SELECT id,id,$now,100 FROM holdings")
                    sql.execSQL("DROP TABLE seq")
                }
                val query = measureTimeMillis { assertEquals(100006, db.ledger().entries().size) }
                val full = measureTimeMillis {
                    val data = repo.dashboard()
                    assertEquals(1000, data.goals.size)
                    assertEquals(Bdt(1200600), data.point.summary.netWorth)
                }
                val ready = CompletableDeferred<Unit>()
                val changed = async {
                    repo.observeDashboard(null, false).first {
                        ready.complete(Unit)
                        it.point.summary.netWorth == Bdt(1200700)
                    }
                }
                val invalidate = withTimeout(90000) {
                    ready.await()
                    measureTimeMillis {
                        db.wealth().addValuation(ValuationEntity("reprice", "h1", now + 1, 200))
                        changed.await()
                    }
                }
                profileLog("db", "API35 synthetic ms save=$saves goal=$contributions refresh=$refresh query=$query full=$full invalidation=$invalidate")
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
