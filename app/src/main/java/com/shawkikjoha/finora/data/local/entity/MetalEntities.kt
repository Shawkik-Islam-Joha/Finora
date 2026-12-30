package com.shawkikjoha.finora.data.local.entity

import androidx.room.*

@Entity(
    tableName = "metal_details",
    foreignKeys = [ForeignKey(entity = HoldingEntity::class, parentColumns = ["id"],
        childColumns = ["holdingId"], onDelete = ForeignKey.RESTRICT)],
)
data class MetalEntity(
    @PrimaryKey val holdingId: String,
    val metal: String,
    val form: String,
    val purity: String,
    val gross: String,
    val stones: String,
    val unit: String,
    val makingMinor: Long,
    val notes: String,
)

@Entity(tableName = "metal_prices", indices = [Index("metal", "purity", "asOfMillis", "id")])
data class MetalPriceEntity(
    @PrimaryKey val id: String,
    val metal: String,
    val purity: String,
    val asOfMillis: Long,
    val unit: String,
    val priceMinor: Long,
    val deduction: String,
)
