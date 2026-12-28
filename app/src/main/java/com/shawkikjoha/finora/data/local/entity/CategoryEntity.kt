package com.shawkikjoha.finora.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.shawkikjoha.finora.domain.CategoryKind

@Entity(
    tableName = "categories",
    // SQLite requires a unique parent key for the ledger's composite foreign key.
    indices = [Index(value = ["id", "kind"], unique = true)],
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: CategoryKind,
    val iconKey: String? = null,
    val colorArgb: Int? = null,
    val isArchived: Boolean = false,
) {
    init {
        require(id.isNotBlank() && name.isNotBlank())
    }
}
