package com.shawkikjoha.finora.data.local.dao

import androidx.room.*
import com.shawkikjoha.finora.data.local.entity.*

@Dao
interface DebtDao {
    @Query("SELECT * FROM counterparties") suspend fun parties(): List<CounterpartyEntity>
    @Query("SELECT * FROM loan_terms") suspend fun terms(): List<LoanTermsEntity>
    @Query("SELECT * FROM loan_dues ORDER BY loanId, number") suspend fun dues(): List<LoanDueEntity>
    @Query("SELECT * FROM loan_receipts") suspend fun receipts(): List<LoanReceiptEntity>
    @Query("SELECT * FROM wealth_events WHERE kind = 'LOAN'") suspend fun events(): List<WealthEventEntity>
    @Query("SELECT transactionId FROM wealth_links l JOIN wealth_events e ON e.id = l.eventId WHERE e.kind = 'LOAN'")
    suspend fun linkedIds(): List<String>

    @Insert suspend fun insert(row: LoanTermsEntity)
    @Insert suspend fun insert(row: LoanReceiptEntity)
    @Insert suspend fun schedule(rows: List<LoanDueEntity>)
    @Update suspend fun update(row: LoanTermsEntity): Int
    @Query("DELETE FROM loan_receipts WHERE eventId = :id") suspend fun removeReceipt(id: String): Int
    @Query("DELETE FROM repayments WHERE eventId = :id") suspend fun removePayment(id: String): Int
    @Query("DELETE FROM loan_dues WHERE loanId = :id") suspend fun removeDues(id: String)
    @Query("DELETE FROM loan_terms WHERE loanId = :id") suspend fun removeTerms(id: String)
    @Query("DELETE FROM loans WHERE id = :id") suspend fun removeLoan(id: String): Int
}
