package com.trackit.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "budget_settings")
data class BudgetSettingEntity(
    @PrimaryKey
    val id: String = DEFAULT_ID,
    val monthlyBudget: Double = 0.0
) {
    companion object {
        const val DEFAULT_ID = "default"
    }
}
