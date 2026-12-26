package com.trackit.app.data.local.dao

import androidx.room.*
import com.trackit.app.data.local.entity.CategoryBudgetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryBudgetDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(budget: CategoryBudgetEntity)

    @Query("SELECT * FROM category_budgets")
    fun getAllBudgets(): Flow<List<CategoryBudgetEntity>>

    @Query("SELECT * FROM category_budgets WHERE categoryId = :categoryId LIMIT 1")
    suspend fun getBudgetByCategorySync(categoryId: String): CategoryBudgetEntity?

    @Query("SELECT * FROM category_budgets WHERE categoryId = :categoryId LIMIT 1")
    fun getBudgetByCategory(categoryId: String): Flow<CategoryBudgetEntity?>

    @Query("UPDATE category_budgets SET lastWarningMonth = :month WHERE categoryId = :categoryId")
    suspend fun updateLastWarningMonth(categoryId: String, month: String)

    @Query("UPDATE category_budgets SET categoryId = :newCategoryId WHERE categoryId = :oldCategoryId")
    suspend fun migrateCategoryId(oldCategoryId: String, newCategoryId: String)

    @Delete
    suspend fun delete(budget: CategoryBudgetEntity)
}
