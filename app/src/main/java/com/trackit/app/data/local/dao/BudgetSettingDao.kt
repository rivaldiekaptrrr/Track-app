package com.trackit.app.data.local.dao

import androidx.room.*
import com.trackit.app.data.local.entity.BudgetSettingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetSettingDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(setting: BudgetSettingEntity)

    @Query("SELECT * FROM budget_settings WHERE id = :id LIMIT 1")
    fun getBudgetSetting(id: String = BudgetSettingEntity.DEFAULT_ID): Flow<BudgetSettingEntity?>

    @Query("SELECT * FROM budget_settings WHERE id = :id LIMIT 1")
    suspend fun getBudgetSettingSync(id: String = BudgetSettingEntity.DEFAULT_ID): BudgetSettingEntity?

    @Query("UPDATE budget_settings SET monthlyBudget = :budget WHERE id = :id")
    suspend fun updateBudget(budget: Double, id: String = BudgetSettingEntity.DEFAULT_ID)
}
