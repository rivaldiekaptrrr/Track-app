package com.trackit.app.data.local.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Keep
@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["categoryId"]),
        Index(value = ["accountId"]),
        Index(value = ["transferId"])
    ]
)
data class TransactionEntity(
    @PrimaryKey
    val id: String = java.util.UUID.randomUUID().toString(),
    val amount: Double,
    val description: String,
    val categoryId: String?,
    val date: Long, // epoch millis
    val createdAt: Long = System.currentTimeMillis(),
    val isRecurring: Boolean = false,
    val recurringType: String? = null, // "DAILY", "WEEKLY", "MONTHLY"
    val recurringDayOfMonth: Int? = null,
    val parentRecurringId: String? = null,
    val lastGeneratedDate: Long? = null,
    @ColumnInfo(defaultValue = "EXPENSE")
    val type: String = "EXPENSE", // "EXPENSE" or "INCOME"
    val accountId: String? = null,
    val transferId: String? = null,
    @ColumnInfo(defaultValue = "0")
    val isAdjustment: Boolean = false
)
