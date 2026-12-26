package com.trackit.app.data.repository

import com.trackit.app.data.local.dao.BudgetSettingDao
import com.trackit.app.data.local.entity.BudgetSettingEntity
import com.trackit.app.util.SyncManager
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BudgetRepository @Inject constructor(
    private val budgetSettingDao: BudgetSettingDao,
    private val syncManager: SyncManager
) {
    fun getBudgetSetting(): Flow<BudgetSettingEntity?> =
        budgetSettingDao.getBudgetSetting()

    suspend fun getBudgetSettingSync(): BudgetSettingEntity? =
        budgetSettingDao.getBudgetSettingSync()

    suspend fun saveBudget(budget: Double) {
        val setting = BudgetSettingEntity(id = BudgetSettingEntity.DEFAULT_ID, monthlyBudget = budget)
        val existing = budgetSettingDao.getBudgetSettingSync()
        if (existing != null) {
            budgetSettingDao.updateBudget(budget)
        } else {
            budgetSettingDao.insert(setting)
        }
        syncManager.pushBudgetSetting(setting)
    }
}
