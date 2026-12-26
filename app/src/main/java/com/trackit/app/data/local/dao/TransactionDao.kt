package com.trackit.app.data.local.dao

import androidx.room.*
import com.trackit.app.data.local.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transaction: TransactionEntity): Long

    @Update
    suspend fun update(transaction: TransactionEntity)

    @Delete
    suspend fun delete(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE createdAt = :createdAt LIMIT 1")
    suspend fun getByCreatedAt(createdAt: Long): TransactionEntity?

    @Query("UPDATE transactions SET categoryId = :newCategoryId WHERE categoryId = :oldCategoryId")
    suspend fun updateTransactionsCategory(oldCategoryId: String, newCategoryId: String)

    @Query("SELECT * FROM transactions WHERE categoryId = :categoryId")
    suspend fun getByCategoryId(categoryId: String): List<TransactionEntity>

    @Query("""
        SELECT * FROM transactions 
        WHERE id = :id 
           OR id = :parentRecurringId 
           OR (parentRecurringId IS NOT NULL AND (parentRecurringId = :id OR parentRecurringId = :parentRecurringId))
    """)
    suspend fun getRecurringChain(id: String, parentRecurringId: String? = null): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :categoryId")
    suspend fun countTransactionsByCategory(categoryId: String): Int

    @Query("SELECT * FROM transactions ORDER BY date DESC, createdAt DESC")
    fun getAllTransactions(): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions 
        WHERE date >= :startOfMonth AND date < :endOfMonth
        ORDER BY date DESC, createdAt DESC
    """)
    fun getTransactionsByMonth(startOfMonth: Long, endOfMonth: Long): Flow<List<TransactionEntity>>

    @Query("""
        SELECT COALESCE(SUM(amount), 0.0) FROM transactions 
        WHERE date >= :startOfMonth AND date < :endOfMonth AND type = 'EXPENSE'
        AND (:includeAdjustments = 1 OR isAdjustment = 0)
        AND (
            transferId IS NULL
            OR (
                EXISTS (
                    SELECT 1 FROM transfers t
                    INNER JOIN accounts af ON af.id = t.fromAccountId
                    INNER JOIN accounts at ON at.id = t.toAccountId
                    WHERE t.id = transactions.transferId AND (af.kind = 'DEBT' OR at.kind = 'DEBT')
                ) AND :includeDebt = 1
            )
            OR (
                NOT EXISTS (
                    SELECT 1 FROM transfers t
                    INNER JOIN accounts af ON af.id = t.fromAccountId
                    INNER JOIN accounts at ON at.id = t.toAccountId
                    WHERE t.id = transactions.transferId AND (af.kind = 'DEBT' OR at.kind = 'DEBT')
                ) AND :includeTransfers = 1
            )
        )
    """)
    fun getTotalSpentInMonth(
        startOfMonth: Long,
        endOfMonth: Long,
        includeTransfers: Boolean = false,
        includeAdjustments: Boolean = false,
        includeDebt: Boolean = false
    ): Flow<Double>

    @Query("""
        SELECT COALESCE(SUM(amount), 0.0) FROM transactions 
        WHERE date >= :startOfMonth AND date < :endOfMonth AND type = 'INCOME'
        AND (:includeAdjustments = 1 OR isAdjustment = 0)
        AND (
            transferId IS NULL
            OR (
                EXISTS (
                    SELECT 1 FROM transfers t
                    INNER JOIN accounts af ON af.id = t.fromAccountId
                    INNER JOIN accounts at ON at.id = t.toAccountId
                    WHERE t.id = transactions.transferId AND (af.kind = 'DEBT' OR at.kind = 'DEBT')
                ) AND :includeDebt = 1
            )
            OR (
                NOT EXISTS (
                    SELECT 1 FROM transfers t
                    INNER JOIN accounts af ON af.id = t.fromAccountId
                    INNER JOIN accounts at ON at.id = t.toAccountId
                    WHERE t.id = transactions.transferId AND (af.kind = 'DEBT' OR at.kind = 'DEBT')
                ) AND :includeTransfers = 1
            )
        )
    """)
    fun getTotalIncomeInMonth(
        startOfMonth: Long,
        endOfMonth: Long,
        includeTransfers: Boolean = false,
        includeAdjustments: Boolean = false,
        includeDebt: Boolean = false
    ): Flow<Double>

    @Query("""
        SELECT COALESCE(SUM(amount), 0.0) FROM transactions 
        WHERE date >= :startOfMonth AND date < :endOfMonth AND type = 'EXPENSE'
        AND transferId IS NULL AND isAdjustment = 0
    """)
    suspend fun getTotalSpentInMonthSync(startOfMonth: Long, endOfMonth: Long): Double

    @Query("""
        SELECT categoryId, COALESCE(SUM(amount), 0.0) as total 
        FROM transactions 
        WHERE date >= :startOfMonth AND date < :endOfMonth
        AND transferId IS NULL AND isAdjustment = 0
        GROUP BY categoryId
    """)
    fun getSpendingByCategory(startOfMonth: Long, endOfMonth: Long): Flow<List<CategorySpending>>

    @Query("""
        SELECT categoryId, COALESCE(SUM(amount), 0.0) as total 
        FROM transactions 
        WHERE date >= :startOfMonth AND date < :endOfMonth AND type = :type
        AND (:includeAdjustments = 1 OR isAdjustment = 0)
        AND (
            transferId IS NULL
            OR (
                EXISTS (
                    SELECT 1 FROM transfers t
                    INNER JOIN accounts af ON af.id = t.fromAccountId
                    INNER JOIN accounts at ON at.id = t.toAccountId
                    WHERE t.id = transactions.transferId AND (af.kind = 'DEBT' OR at.kind = 'DEBT')
                ) AND :includeDebt = 1
            )
            OR (
                NOT EXISTS (
                    SELECT 1 FROM transfers t
                    INNER JOIN accounts af ON af.id = t.fromAccountId
                    INNER JOIN accounts at ON at.id = t.toAccountId
                    WHERE t.id = transactions.transferId AND (af.kind = 'DEBT' OR at.kind = 'DEBT')
                ) AND :includeTransfers = 1
            )
        )
        GROUP BY categoryId
    """)
    fun getSpendingByCategoryAndType(
        startOfMonth: Long,
        endOfMonth: Long,
        type: String,
        includeTransfers: Boolean = false,
        includeAdjustments: Boolean = false,
        includeDebt: Boolean = false
    ): Flow<List<CategorySpending>>

    @Query("SELECT * FROM transactions WHERE accountId = :accountId ORDER BY date DESC, createdAt DESC")
    fun getTransactionsByAccount(accountId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE transferId = :transferId ORDER BY type DESC, createdAt ASC")
    suspend fun getByTransferId(transferId: String): List<TransactionEntity>

    @Query("DELETE FROM transactions WHERE transferId = :transferId")
    suspend fun deleteByTransferId(transferId: String)

    @Query("DELETE FROM transactions WHERE accountId = :accountId")
    suspend fun deleteByAccountId(accountId: String)

    @Query("""
        SELECT * FROM transactions 
        WHERE date >= :startDate AND date <= :endDate
        ORDER BY date DESC, createdAt DESC
    """)
    suspend fun getTransactionsByDateRange(startDate: Long, endDate: Long): List<TransactionEntity>

    @Query("SELECT COALESCE(SUM(amount), 0.0) FROM transactions WHERE type = 'INCOME'")
    fun getAllTimeIncome(): Flow<Double>

    @Query("SELECT COALESCE(SUM(amount), 0.0) FROM transactions WHERE type = 'EXPENSE'")
    fun getAllTimeExpense(): Flow<Double>

    @Query("""
        SELECT COALESCE(SUM(amount), 0.0) FROM transactions 
        WHERE categoryId = :categoryId AND date >= :startOfMonth AND date < :endOfMonth AND type = 'EXPENSE'
        AND transferId IS NULL AND isAdjustment = 0
    """)
    suspend fun getTotalSpentByCategoryInMonthSync(categoryId: String, startOfMonth: Long, endOfMonth: Long): Double

    @Query("SELECT * FROM transactions WHERE isRecurring = 1")
    suspend fun getAllRecurringTransactions(): List<TransactionEntity>

    @Query("""
        UPDATE transactions 
        SET isRecurring = 0 
        WHERE id = :id 
           OR id = :parentRecurringId 
           OR (parentRecurringId IS NOT NULL AND (parentRecurringId = :id OR parentRecurringId = :parentRecurringId))
    """)
    suspend fun disableRecurringChain(id: String, parentRecurringId: String? = null)

    @Query("""
        SELECT * FROM transactions 
        WHERE (id = :parentId OR parentRecurringId = :parentId) 
          AND date >= :startOfDay AND date < :endOfDay 
        LIMIT 1
    """)
    suspend fun findGeneratedTransactionForDate(parentId: String, startOfDay: Long, endOfDay: Long): TransactionEntity?

    @Query("SELECT * FROM transactions ORDER BY date DESC, createdAt DESC LIMIT :limit")
    fun getRecentTransactions(limit: Int = 10): Flow<List<TransactionEntity>>

    @Query("""
        SELECT COUNT(*) FROM transactions 
        WHERE date >= :startOfDay AND date < :endOfDay AND type = 'EXPENSE'
        AND transferId IS NULL AND isAdjustment = 0
    """)
    suspend fun countExpensesForDaySync(startOfDay: Long, endOfDay: Long): Int

    @Query("""
        SELECT * FROM transactions 
        WHERE date >= :startDate AND date <= :endDate AND type = :type
        AND (:includeAdjustments = 1 OR isAdjustment = 0)
        AND (
            transferId IS NULL
            OR (
                EXISTS (
                    SELECT 1 FROM transfers t
                    INNER JOIN accounts af ON af.id = t.fromAccountId
                    INNER JOIN accounts at ON at.id = t.toAccountId
                    WHERE t.id = transactions.transferId AND (af.kind = 'DEBT' OR at.kind = 'DEBT')
                ) AND :includeDebt = 1
            )
            OR (
                NOT EXISTS (
                    SELECT 1 FROM transfers t
                    INNER JOIN accounts af ON af.id = t.fromAccountId
                    INNER JOIN accounts at ON at.id = t.toAccountId
                    WHERE t.id = transactions.transferId AND (af.kind = 'DEBT' OR at.kind = 'DEBT')
                ) AND :includeTransfers = 1
            )
        )
        ORDER BY date ASC
    """)
    fun getTransactionsByDateRangeFlow(
        startDate: Long,
        endDate: Long,
        type: String,
        includeTransfers: Boolean = false,
        includeAdjustments: Boolean = false,
        includeDebt: Boolean = false
    ): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions 
        WHERE (:type = 'ALL' OR type = :type)
        AND (:query = '' OR description LIKE '%' || :query || '%')
        AND (:startDate = 0 OR date >= :startDate)
        AND (:endDate = 0 OR date <= :endDate)
        ORDER BY date DESC, createdAt DESC
    """)
    fun searchTransactions(query: String, startDate: Long, endDate: Long, type: String): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions 
        WHERE date >= :startOfMonth AND date < :endOfMonth 
        AND type = :type
        AND transferId IS NULL AND isAdjustment = 0
        AND (
            (:categoryId IS NULL AND (categoryId IS NULL OR categoryId = '' OR categoryId = 'uncategorized'))
            OR categoryId = :categoryId
        )
        ORDER BY date DESC, createdAt DESC
    """)
    fun getTransactionsByCategoryAndMonth(
        categoryId: String?,
        startOfMonth: Long,
        endOfMonth: Long,
        type: String
    ): Flow<List<TransactionEntity>>
}

data class CategorySpending(
    val categoryId: String?,
    val total: Double
)
