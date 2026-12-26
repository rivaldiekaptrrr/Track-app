package com.trackit.app.data.repository

import com.trackit.app.data.local.dao.CategoryBudgetDao
import com.trackit.app.data.local.entity.CategoryBudgetEntity
import com.trackit.app.util.SyncManager
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CategoryBudgetRepository @Inject constructor(
    private val categoryBudgetDao: CategoryBudgetDao,
    private val syncManager: SyncManager
) {
    fun getAllBudgets(): Flow<List<CategoryBudgetEntity>> =
        categoryBudgetDao.getAllBudgets()

    suspend fun getBudgetByCategorySync(categoryId: String): CategoryBudgetEntity? =
        categoryBudgetDao.getBudgetByCategorySync(categoryId)

    fun getBudgetByCategory(categoryId: String): Flow<CategoryBudgetEntity?> =
        categoryBudgetDao.getBudgetByCategory(categoryId)

    suspend fun saveBudget(budget: CategoryBudgetEntity) {
        categoryBudgetDao.insert(budget)
        syncManager.pushCategoryBudget(budget)
    }

    suspend fun deleteBudget(budget: CategoryBudgetEntity) {
        categoryBudgetDao.delete(budget)
        syncManager.deleteCategoryBudget(budget)
    }

    suspend fun updateLastWarningMonth(categoryId: String, month: String) {
        categoryBudgetDao.updateLastWarningMonth(categoryId, month)
    }
}
