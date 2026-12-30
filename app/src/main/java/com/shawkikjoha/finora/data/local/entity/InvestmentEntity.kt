package com.shawkikjoha.finora.data.local.entity

import androidx.room.*

@Entity(
    tableName = "investment_entries",
    foreignKeys = [
        ForeignKey(entity = WealthEventEntity::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = HoldingEntity::class, parentColumns = ["id"], childColumns = ["holdingId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("holdingId", "day", "eventId")],
)
data class InvestmentEntity(
    @PrimaryKey val eventId: String,
    val holdingId: String,
    val day: Long,
    val operation: String,
    val ownership: String,
    val valueMinor: Long,
    val rate: String,
    val notes: String,
)
