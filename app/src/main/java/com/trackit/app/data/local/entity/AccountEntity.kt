package com.trackit.app.data.local.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object AccountKind {
    const val REGULAR = "REGULAR"
    const val DEBT = "DEBT"
}

@Keep
@Entity(
    tableName = "accounts",
    foreignKeys = [
        ForeignKey(
            entity = AccountGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["groupId"])]
)
data class AccountEntity(
    @PrimaryKey
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    @ColumnInfo(defaultValue = "IDR")
    val currency: String = "IDR",
    @ColumnInfo(defaultValue = "0.0")
    val initialBalance: Double = 0.0,
    @ColumnInfo(defaultValue = "account_balance_wallet")
    val iconName: String = "account_balance_wallet",
    @ColumnInfo(defaultValue = "#1565C0")
    val colorHex: String = "#1565C0",
    val groupId: String? = null,
    @ColumnInfo(defaultValue = "0")
    val sortOrder: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val excludeFromAllAccounts: Boolean = false,
    @ColumnInfo(defaultValue = "REGULAR")
    val kind: String = AccountKind.REGULAR,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
