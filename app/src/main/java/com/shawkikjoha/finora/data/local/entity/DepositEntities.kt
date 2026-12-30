package com.shawkikjoha.finora.data.local.entity

import androidx.room.*

@Entity(tableName = "deposit_terms", foreignKeys = [
    ForeignKey(entity = DepositPlanEntity::class, parentColumns = ["id"], childColumns = ["planId"], onDelete = ForeignKey.RESTRICT),
    ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["paymentId"], onDelete = ForeignKey.RESTRICT),
    ForeignKey(entity = DepositPlanEntity::class, parentColumns = ["id"], childColumns = ["previousId"], onDelete = ForeignKey.RESTRICT),
], indices = [Index("paymentId"), Index("previousId", unique = true)])
data class DepositTermsEntity(
    @PrimaryKey val planId: String,
    val paymentId: String,
    val dueDay: Int,
    val frequency: Int,
    val compounds: Int,
    val tax: Long,
    val fees: Long,
    val adjustment: Long,
    val renew: Boolean,
    val notes: String,
    val previousId: String?,
    val closed: Boolean = false,
)

@Entity(tableName = "deposit_actions", foreignKeys = [
    ForeignKey(entity = DepositPlanEntity::class, parentColumns = ["id"], childColumns = ["planId"], onDelete = ForeignKey.RESTRICT),
    ForeignKey(entity = WealthEventEntity::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.RESTRICT),
], indices = [Index("planId", "day")])
data class DepositActionEntity(
    @PrimaryKey val eventId: String,
    val planId: String,
    val day: Long,
    val action: String,
    val amount: Long,
    val fee: Long,
    val reversed: Boolean = false,
)
