package com.shawkikjoha.finora.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

// Room persists the enum names. Changing an existing name requires a migration.
enum class AccountType { CASH, BANK, MOBILE_WALLET, SAVINGS, DEPOSIT, OTHER }

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: AccountType,
    val openedOnEpochDay: Long,
    val openingBalanceMinor: Long = 0,
    val currencyCode: String = "BDT",
    val notes: String? = null,
    val iconKey: String? = null,
    val colorArgb: Int? = null,
    val isArchived: Boolean = false,
) {
    init {
        require(id.isNotBlank() && name.isNotBlank())
        require(currencyCode == "BDT") { "Only BDT accounts are supported" }
    }
}
