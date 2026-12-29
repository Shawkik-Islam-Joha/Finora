package com.shawkikjoha.finora.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.shawkikjoha.finora.data.local.entity.*

/** Low-level rows. Group financial commands with their links in a single Room transaction. */
@Dao
interface WealthDao {
    @Insert suspend fun addInvestment(row: InvestmentEntity)

    @Query("""
        SELECT i.*, h.name, h.assetClass, h.unit, m.quantity, m.amountMinor, m.feesMinor, t.accountId
        FROM investment_entries i JOIN holdings h ON h.id = i.holdingId
        JOIN wealth_events e ON e.id = i.eventId
        LEFT JOIN asset_movements m ON m.eventId = i.eventId
        LEFT JOIN wealth_links l ON l.eventId = i.eventId
        LEFT JOIN transactions t ON t.id = l.transactionId
        WHERE e.occurredAtMillis <= :cutoff AND i.day <= :day
        ORDER BY i.holdingId, i.day, e.occurredAtMillis, i.eventId
    """)
    suspend fun investments(cutoff: Long, day: Long): List<InvestmentRow>

    @Query("SELECT transactionId FROM wealth_links JOIN investment_entries USING(eventId)")
    suspend fun investmentLinks(): List<String>

    @Query("DELETE FROM investment_entries WHERE eventId = :id")
    suspend fun removeInvestment(id: String): Int

    @Insert suspend fun addMetal(row: MetalEntity)
    @Insert suspend fun addPrice(row: MetalPriceEntity)
    @androidx.room.Update suspend fun updateMetal(row: MetalEntity): Int
    @androidx.room.Update suspend fun updateHolding(row: HoldingEntity): Int

    @Query("SELECT * FROM metal_details")
    suspend fun metals(): List<MetalEntity>

    @Query("SELECT * FROM holdings WHERE id IN (SELECT holdingId FROM metal_details) ORDER BY name, id")
    suspend fun metalHoldings(): List<HoldingEntity>

    @Query("SELECT * FROM metal_prices WHERE asOfMillis <= :cutoff ORDER BY asOfMillis DESC, id DESC")
    suspend fun metalPrices(cutoff: Long): List<MetalPriceEntity>

    @Query("""
        SELECT e.id, e.occurredAtMillis, t.accountId FROM wealth_events e
        JOIN asset_movements m ON m.eventId = e.id
        JOIN metal_details d ON d.holdingId = m.holdingId
        LEFT JOIN wealth_links l ON l.eventId = e.id AND l.role = 'PRINCIPAL'
        LEFT JOIN transactions t ON t.id = l.transactionId
    """)
    suspend fun metalEvents(): List<MetalEventRow>

    @Query("DELETE FROM asset_movements WHERE eventId = :id")
    suspend fun removeMovement(id: String): Int

    @Query("DELETE FROM metal_prices WHERE id = :id")
    suspend fun removePrice(id: String): Int

    @androidx.room.Update suspend fun updateGoal(row: GoalEntity): Int

    @Query("SELECT * FROM goals ORDER BY name, id")
    suspend fun goals(): List<GoalEntity>

    @Query("""
        SELECT a.goalId, a.accountId, a.deltaMinor, a.eventId, e.occurredAtMillis,
               EXISTS(SELECT 1 FROM wealth_links l WHERE l.eventId = a.eventId) AS transferred,
               (SELECT g.name FROM goal_allocations b JOIN goals g ON b.goalId = g.id
                WHERE b.eventId = a.eventId AND b.goalId != a.goalId LIMIT 1) AS peer
        FROM goal_allocations a JOIN wealth_events e ON e.id = a.eventId
        ORDER BY e.occurredAtMillis DESC, e.id DESC
    """)
    suspend fun contributions(): List<GoalChange>

    @Query("SELECT a.accountId, a.goalId, g.name, a.deltaMinor FROM goal_allocations a JOIN goals g ON g.id = a.goalId")
    suspend fun reservationRows(): List<ReservationRow>

    @Insert suspend fun addEvent(row: WealthEventEntity)
    @Insert suspend fun link(row: WealthLinkEntity)
    @Insert suspend fun addGoal(row: GoalEntity)
    @Insert suspend fun allocate(row: AllocationEntity)
    @Insert suspend fun addPlan(row: DepositPlanEntity)
    @Insert suspend fun addInstallment(row: InstallmentEntity)
    @Insert suspend fun addPayment(row: DepositPaymentEntity)
    @Query("SELECT * FROM holdings")
    suspend fun holdings(): List<HoldingEntity>

    @Insert suspend fun addHolding(row: HoldingEntity)
    @Insert suspend fun addMovement(row: AssetMovementEntity)
    @Insert suspend fun addValuation(row: ValuationEntity)
    @Insert suspend fun addCounterparty(row: CounterpartyEntity)
    @Insert suspend fun addLoan(row: LoanEntity)
    @Insert suspend fun addRepayment(row: RepaymentEntity)

    @Query("SELECT * FROM wealth_events WHERE id = :id")
    suspend fun event(id: String): WealthEventEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM wealth_links WHERE transactionId = :id)")
    suspend fun linked(id: String): Boolean

    @Query("SELECT * FROM goals WHERE id = :id")
    suspend fun goal(id: String): GoalEntity?

    @Query("SELECT * FROM goal_allocations WHERE accountId = :accountId")
    suspend fun allocations(accountId: String): List<AllocationEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM deposit_plans WHERE accountId = :id)")
    suspend fun hasPlan(id: String): Boolean

    @Query("""
        SELECT a.* FROM goal_allocations a JOIN wealth_events e ON e.id = a.eventId
        WHERE a.goalId = :goalId ORDER BY e.occurredAtMillis DESC, e.id DESC, a.accountId
    """)
    suspend fun goalHistory(goalId: String): List<AllocationEntity>

    @Query("SELECT * FROM deposit_installments WHERE dueDay BETWEEN :start AND :end ORDER BY dueDay, id")
    suspend fun installments(start: Long, end: Long): List<InstallmentEntity>

    @Query("SELECT * FROM deposit_payments WHERE installmentId = :id")
    suspend fun payments(id: String): List<DepositPaymentEntity>

    @Query("""
        SELECT m.* FROM asset_movements m JOIN wealth_events e ON e.id = m.eventId
        WHERE m.holdingId = :id ORDER BY e.occurredAtMillis, e.id
    """)
    suspend fun movements(id: String): List<AssetMovementEntity>

    @Query("""
        SELECT * FROM valuations WHERE holdingId = :id AND asOfMillis <= :cutoff
        ORDER BY asOfMillis DESC, id DESC LIMIT 1
    """)
    suspend fun valuation(id: String, cutoff: Long): ValuationEntity?

    @Query("""
        SELECT m.* FROM asset_movements m JOIN wealth_events e ON m.eventId = e.id
        WHERE e.occurredAtMillis <= :cutoff
          AND NOT EXISTS (SELECT 1 FROM investment_entries i WHERE i.eventId = m.eventId)
        ORDER BY e.occurredAtMillis, e.id
    """)
    suspend fun nonInvestmentMovements(cutoff: Long): List<AssetMovementEntity>

    @Query("""
        SELECT v.* FROM holdings h JOIN valuations v ON v.id = (
            SELECT id FROM valuations WHERE holdingId = h.id AND asOfMillis <= :cutoff
            ORDER BY asOfMillis DESC, id DESC LIMIT 1
        )
    """)
    suspend fun latestPrices(cutoff: Long): List<ValuationEntity>

    @Query("""
        SELECT r.* FROM repayments r JOIN wealth_events e ON r.eventId = e.id
        WHERE e.occurredAtMillis <= :cutoff ORDER BY e.occurredAtMillis, e.id
    """)
    suspend fun postedRepayments(cutoff: Long): List<RepaymentEntity>

    @Query("SELECT * FROM loans ORDER BY dueDay, id")
    suspend fun loans(): List<LoanEntity>

    @Query("""
        SELECT r.* FROM repayments r JOIN wealth_events e ON e.id = r.eventId
        WHERE r.loanId = :id ORDER BY e.occurredAtMillis, e.id
    """)
    suspend fun repayments(id: String): List<RepaymentEntity>
}

data class ReservationRow(val accountId: String, val goalId: String, val name: String, val deltaMinor: Long)

data class GoalChange(val goalId: String, val accountId: String, val deltaMinor: Long,
    val eventId: String, val occurredAtMillis: Long, val transferred: Boolean, val peer: String?)

data class MetalEventRow(val id: String, val occurredAtMillis: Long, val accountId: String?)

data class InvestmentRow(
    @androidx.room.Embedded val entry: InvestmentEntity,
    val name: String, val assetClass: String, val unit: String,
    val quantity: String?, val amountMinor: Long?, val feesMinor: Long?, val accountId: String?,
)
