package com.trackit.app.data.local.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Header for an account-to-account transfer (double-entry).
 * Amounts live in the two linked rows in [TransactionEntity] sharing [id] as `transferId`.
 */
@Keep
@Entity(
    tableName = "transfers",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["fromAccountId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["toAccountId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["fromAccountId"]),
        Index(value = ["toAccountId"])
    ]
)
data class TransferEntity(
    @PrimaryKey
    val id: String = java.util.UUID.randomUUID().toString(),
    val fromAccountId: String,
    val toAccountId: String,
    val date: Long,
    @ColumnInfo(defaultValue = "")
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
