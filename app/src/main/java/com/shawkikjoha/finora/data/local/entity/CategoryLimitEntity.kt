package com.shawkikjoha.finora.data.local.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Relation

@Entity(
    tableName = "category_limits",
    primaryKeys = ["budgetId", "categoryId"],
    indices = [Index("categoryId")],
    foreignKeys = [
        ForeignKey(entity = BudgetEntity::class, parentColumns = ["id"], childColumns = ["budgetId"],
            onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT),
    ],
)
data class CategoryLimitEntity(
    val budgetId: String,
    val categoryId: String,
    val units: Long,
    val caution: Int,
    val near: Int,
)

data class BudgetWithLimits(
    @Embedded val budget: BudgetEntity,
    @Relation(parentColumn = "id", entityColumn = "budgetId") val limits: List<CategoryLimitEntity>,
)
