package com.shawkikjoha.finora.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** One independent snapshot per month. Templates and snapshots have separate keys. */
@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey val id: String,
    val monthDay: Long,
    val cycleDay: Int,
    val fixedMinor: Long?,
    val incomeBasisPoints: Int?,
    val plannedIncomeMinor: Long?,
    val template: Boolean,
    val archived: Boolean,
    val rolloverMode: String? = null,
    val rolloverCapMinor: Long? = null,
)
