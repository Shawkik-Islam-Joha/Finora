package com.shawkikjoha.finora.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class TransactionKind { INCOME, EXPENSE, TRANSFER }

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["destinationAccountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        // When categoryId is present, its kind must match the transaction.
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id", "kind"],
            childColumns = ["categoryId", "kind"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["accountId", "occurredAtMillis"]),
        Index(value = ["destinationAccountId", "occurredAtMillis"]),
        Index(value = ["categoryId", "kind", "occurredAtMillis"]),
        Index(value = ["occurredAtMillis", "id"]),
    ],
)
data class TransactionEntity(
    // Generate once per submission and reuse this ID on retries.
    @PrimaryKey val id: String,
    val accountId: String,
    val kind: TransactionKind,
    val amountMinor: Long,
    val occurredAtMillis: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long = createdAtMillis,
    val destinationAccountId: String? = null,
    val categoryId: String? = null,
    val description: String? = null,
) {
    init {
        require(id.isNotBlank() && accountId.isNotBlank())
        require(amountMinor > 0) { "Amounts must be positive minor units" }
        if (kind == TransactionKind.TRANSFER) {
            require(!destinationAccountId.isNullOrBlank() && destinationAccountId != accountId)
            require(categoryId == null) { "Transfers cannot have an income or expense category" }
        } else {
            require(destinationAccountId == null) { "Only transfers have a destination" }
        }
    }
}
