package com.shawkikjoha.finora.data.local.entity

import androidx.room.*

@Entity(
    tableName = "loan_terms",
    foreignKeys = [
        ForeignKey(entity = LoanEntity::class, parentColumns = ["id"], childColumns = ["loanId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("accountId")],
)
data class LoanTermsEntity(
    @PrimaryKey val loanId: String,
    val originalMinor: Long,
    val accountId: String?,
    val funded: Boolean,
    val method: String,
    val frequency: String,
    val notes: String,
    val archived: Boolean,
)

@Entity(
    tableName = "loan_dues",
    primaryKeys = ["loanId", "number"],
    foreignKeys = [ForeignKey(entity = LoanEntity::class, parentColumns = ["id"], childColumns = ["loanId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("loanId", "dueDay", unique = true), Index("dueDay")],
)
data class LoanDueEntity(
    val loanId: String,
    val number: Int,
    val dueDay: Long,
    val principalMinor: Long,
    val interestMinor: Long,
    val feeMinor: Long,
)

@Entity(
    tableName = "loan_receipts",
    foreignKeys = [
        ForeignKey(entity = RepaymentEntity::class, parentColumns = ["eventId"], childColumns = ["eventId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("accountId")],
)
data class LoanReceiptEntity(
    @PrimaryKey val eventId: String,
    val day: Long,
    val accountId: String?,
    val note: String,
    val writeOff: Boolean,
    val installment: Int?,
)
