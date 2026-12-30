package com.shawkikjoha.finora.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.shawkikjoha.finora.domain.LoanDirection

private val rateFormat = Regex("""[0-9]{1,8}(?:\.[0-9]{1,12})?""")
private val quantityFormat = Regex("""[0-9]{1,20}(?:\.[0-9]{1,18})?""")

enum class WealthKind { ALLOCATION, DEPOSIT, ASSET, LOAN }
enum class LinkRole { TRANSFER, PRINCIPAL, INTEREST, FEE, DIVIDEND }
enum class DepositType { DPS, FDR }
enum class AssetAction { OPENING, PURCHASE, GIFT, SALE, LOSS, DAMAGE }

@Entity(tableName = "wealth_events", indices = [Index("occurredAtMillis")])
data class WealthEventEntity(
    @PrimaryKey val id: String,
    val kind: WealthKind,
    val occurredAtMillis: Long,
) {
    init { require(id.isNotBlank()) }
}

@Entity(
    tableName = "wealth_links",
    foreignKeys = [
        ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["transactionId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = WealthEventEntity::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("eventId")],
)
data class WealthLinkEntity(@PrimaryKey val transactionId: String, val eventId: String, val role: LinkRole)

@Entity(
    tableName = "goals",
    indices = [Index("targetDay"), Index("preferredAccountId")],
    foreignKeys = [ForeignKey(entity = AccountEntity::class, parentColumns = ["id"],
        childColumns = ["preferredAccountId"], onDelete = ForeignKey.RESTRICT)],
)
data class GoalEntity(
    @PrimaryKey val id: String,
    val name: String,
    val targetMinor: Long,
    val targetDay: Long? = null,
    val archived: Boolean = false,
    val goalType: String? = null,
    val priority: String? = null,
    val status: String? = null,
    val preferredAccountId: String? = null,
    val notes: String? = null,
    val iconKey: String? = null,
    val colorArgb: Int? = null,
) {
    init { require(id.isNotBlank() && name.isNotBlank() && targetMinor > 0) }
}

@Entity(
    tableName = "goal_allocations",
    primaryKeys = ["eventId", "goalId", "accountId"],
    foreignKeys = [
        ForeignKey(entity = WealthEventEntity::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = GoalEntity::class, parentColumns = ["id"], childColumns = ["goalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("accountId", "goalId"), Index("goalId", "eventId")],
)
data class AllocationEntity(val eventId: String, val goalId: String, val accountId: String, val deltaMinor: Long) {
    init { require(deltaMinor != 0L) }
}

@Entity(
    tableName = "deposit_plans",
    foreignKeys = [ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("accountId"), Index("maturityDay")],
)
data class DepositPlanEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val type: DepositType,
    val institution: String,
    val startDay: Long,
    val maturityDay: Long,
    val annualPercent: String,
    val quotedMaturityMinor: Long? = null,
) {
    init {
        require(id.isNotBlank() && maturityDay > startDay && (quotedMaturityMinor ?: 0) >= 0)
        require(rateFormat.matches(annualPercent))
    }
}

@Entity(
    tableName = "deposit_installments",
    foreignKeys = [ForeignKey(entity = DepositPlanEntity::class, parentColumns = ["id"], childColumns = ["planId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("planId", "dueDay", unique = true), Index("dueDay")],
)
data class InstallmentEntity(@PrimaryKey val id: String, val planId: String, val dueDay: Long, val amountMinor: Long) {
    init { require(id.isNotBlank() && amountMinor > 0) }
}

@Entity(
    tableName = "deposit_payments",
    primaryKeys = ["eventId", "installmentId"],
    foreignKeys = [
        ForeignKey(entity = WealthEventEntity::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = InstallmentEntity::class, parentColumns = ["id"], childColumns = ["installmentId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("installmentId")],
)
data class DepositPaymentEntity(val eventId: String, val installmentId: String, val amountMinor: Long) {
    init { require(amountMinor > 0) }
}

@Entity(tableName = "holdings")
data class HoldingEntity(@PrimaryKey val id: String, val name: String, val assetClass: String, val unit: String) {
    init { require(listOf(id, name, assetClass, unit).none { it.isBlank() }) }
}

@Entity(
    tableName = "asset_movements",
    foreignKeys = [
        ForeignKey(entity = WealthEventEntity::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = HoldingEntity::class, parentColumns = ["id"], childColumns = ["holdingId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("holdingId", "eventId")],
)
data class AssetMovementEntity(
    @PrimaryKey val eventId: String,
    val holdingId: String,
    val action: AssetAction,
    val quantity: String,
    val amountMinor: Long,
    val feesMinor: Long = 0,
) {
    init { require(quantityFormat.matches(quantity) && quantity.toBigDecimal().signum() > 0 && amountMinor >= 0 && feesMinor >= 0) }
}

@Entity(
    tableName = "valuations",
    foreignKeys = [ForeignKey(entity = HoldingEntity::class, parentColumns = ["id"], childColumns = ["holdingId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("holdingId", "asOfMillis", "id")],
)
data class ValuationEntity(
    @PrimaryKey val id: String,
    val holdingId: String,
    val asOfMillis: Long,
    val unitPriceMinor: Long,
) {
    init { require(id.isNotBlank() && unitPriceMinor >= 0) }
}

@Entity(tableName = "counterparties")
data class CounterpartyEntity(@PrimaryKey val id: String, val name: String) {
    init { require(id.isNotBlank() && name.isNotBlank()) }
}

@Entity(
    tableName = "loans",
    foreignKeys = [
        ForeignKey(entity = CounterpartyEntity::class, parentColumns = ["id"], childColumns = ["counterpartyId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = WealthEventEntity::class, parentColumns = ["id"], childColumns = ["openingEventId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("counterpartyId", "startDay"), Index("dueDay"), Index("openingEventId", unique = true)],
)
data class LoanEntity(
    @PrimaryKey val id: String,
    val counterpartyId: String,
    val direction: LoanDirection,
    val principalMinor: Long,
    val startDay: Long,
    val dueDay: Long? = null,
    val openingEventId: String? = null,
    val annualPercent: String = "0",
) {
    init {
        require(id.isNotBlank() && principalMinor > 0 && (dueDay == null || dueDay >= startDay))
        require(rateFormat.matches(annualPercent))
    }
}

@Entity(
    tableName = "repayments",
    foreignKeys = [
        ForeignKey(entity = WealthEventEntity::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LoanEntity::class, parentColumns = ["id"], childColumns = ["loanId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("loanId", "eventId")],
)
data class RepaymentEntity(
    @PrimaryKey val eventId: String,
    val loanId: String,
    val principalMinor: Long,
    val interestMinor: Long = 0,
    val feeMinor: Long = 0,
) {
    init {
        require(principalMinor >= 0 && interestMinor >= 0 && feeMinor >= 0)
        require(Math.addExact(Math.addExact(principalMinor, interestMinor), feeMinor) > 0)
    }
}
