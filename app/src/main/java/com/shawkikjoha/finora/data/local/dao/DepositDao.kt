package com.shawkikjoha.finora.data.local.dao

import androidx.room.*
import com.shawkikjoha.finora.data.local.entity.*

@Dao
interface DepositDao {
    @Query("SELECT transactionId FROM wealth_links WHERE role IN ('TRANSFER','PRINCIPAL')")
    suspend fun linkedTransfers(): List<String>
    @Insert suspend fun insert(row: DepositTermsEntity)
    @Insert suspend fun insert(row: DepositActionEntity)
    @Insert suspend fun schedule(rows: List<InstallmentEntity>)
    @Query("SELECT * FROM deposit_terms") suspend fun terms(): List<DepositTermsEntity>
    @Query("SELECT * FROM deposit_plans ORDER BY maturityDay, id") suspend fun plans(): List<DepositPlanEntity>
    @Query("SELECT * FROM deposit_actions ORDER BY day DESC, eventId DESC") suspend fun actions(): List<DepositActionEntity>
    @Query("SELECT * FROM deposit_installments ORDER BY dueDay") suspend fun dates(): List<InstallmentEntity>
    @Query("SELECT * FROM deposit_payments") suspend fun payments(): List<DepositPaymentEntity>
    @Query("SELECT * FROM wealth_links WHERE eventId = :id") suspend fun links(id: String): List<WealthLinkEntity>
    @Query("DELETE FROM wealth_links WHERE eventId = :id") suspend fun unlink(id: String)
    @Query("DELETE FROM deposit_payments WHERE eventId = :id") suspend fun unpay(id: String)
    @Query("UPDATE deposit_actions SET reversed = 1 WHERE eventId = :id") suspend fun reverse(id: String)
    @Query("UPDATE deposit_terms SET closed = 1 WHERE planId = :id") suspend fun close(id: String)

    @Query("""SELECT a.* FROM deposit_actions a JOIN deposit_plans p ON p.id=a.planId
        JOIN deposit_terms t ON t.planId=p.id WHERE p.accountId=:account AND t.closed=0 AND a.reversed=0""")
    suspend fun activeActions(account: String): List<DepositActionEntity>

    @Query("""SELECT EXISTS(SELECT 1 FROM deposit_terms t JOIN deposit_plans p ON p.id=t.planId
        WHERE t.closed=0 AND (p.accountId=:account OR t.paymentId=:account))""")
    suspend fun active(account: String): Boolean

    @Query("""SELECT a.amount FROM deposit_actions a JOIN deposit_plans p ON p.id=a.planId
        WHERE p.accountId=:account AND a.reversed=0 AND a.action='IMPORT'""")
    suspend fun imported(account: String): List<Long>
}
