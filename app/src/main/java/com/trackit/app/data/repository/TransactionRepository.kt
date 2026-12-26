package com.trackit.app.data.repository

import com.trackit.app.data.local.dao.CategorySpending
import com.trackit.app.data.local.dao.TransactionDao
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.util.SyncManager
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TransactionRepository @Inject constructor(
    private val transactionDao: TransactionDao,
    private val syncManager: SyncManager
) {
    fun getAllTransactions(): Flow<List<TransactionEntity>> =
        transactionDao.getAllTransactions()

    fun getRecentTransactions(limit: Int = 10): Flow<List<TransactionEntity>> =
        transactionDao.getRecentTransactions(limit)

    fun getTransactionsByMonth(startOfMonth: Long, endOfMonth: Long): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByMonth(startOfMonth, endOfMonth)

    fun getTotalSpentInMonth(
        startOfMonth: Long,
        endOfMonth: Long,
        includeTransfers: Boolean = false,
        includeAdjustments: Boolean = false,
        includeDebt: Boolean = false
    ): Flow<Double> =
        transactionDao.getTotalSpentInMonth(
            startOfMonth, endOfMonth, includeTransfers, includeAdjustments, includeDebt
        )

    fun getTotalIncomeInMonth(
        startOfMonth: Long,
        endOfMonth: Long,
        includeTransfers: Boolean = false,
        includeAdjustments: Boolean = false,
        includeDebt: Boolean = false
    ): Flow<Double> =
        transactionDao.getTotalIncomeInMonth(
            startOfMonth, endOfMonth, includeTransfers, includeAdjustments, includeDebt
        )

    suspend fun getTotalSpentInMonthSync(startOfMonth: Long, endOfMonth: Long): Double =
        transactionDao.getTotalSpentInMonthSync(startOfMonth, endOfMonth)

    suspend fun getTotalSpentByCategoryInMonthSync(categoryId: String, startOfMonth: Long, endOfMonth: Long): Double =
        transactionDao.getTotalSpentByCategoryInMonthSync(categoryId, startOfMonth, endOfMonth)

    fun getSpendingByCategory(startOfMonth: Long, endOfMonth: Long): Flow<List<CategorySpending>> =
        transactionDao.getSpendingByCategory(startOfMonth, endOfMonth)

    fun getSpendingByCategoryAndType(
        startOfMonth: Long,
        endOfMonth: Long,
        type: String,
        includeTransfers: Boolean = false,
        includeAdjustments: Boolean = false,
        includeDebt: Boolean = false
    ): Flow<List<CategorySpending>> =
        transactionDao.getSpendingByCategoryAndType(
            startOfMonth, endOfMonth, type, includeTransfers, includeAdjustments, includeDebt
        )

    fun getTransactionsByAccount(accountId: String): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByAccount(accountId)

    fun getTransactionsByCategoryAndMonth(
        categoryId: String?,
        startOfMonth: Long,
        endOfMonth: Long,
        type: String
    ): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByCategoryAndMonth(categoryId, startOfMonth, endOfMonth, type)

    suspend fun getTransactionsByDateRange(startDate: Long, endDate: Long): List<TransactionEntity> =
        transactionDao.getTransactionsByDateRange(startDate, endDate)

    fun getTransactionsByDateRangeFlow(
        startDate: Long,
        endDate: Long,
        type: String,
        includeTransfers: Boolean = false,
        includeAdjustments: Boolean = false,
        includeDebt: Boolean = false
    ): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByDateRangeFlow(
            startDate, endDate, type, includeTransfers, includeAdjustments, includeDebt
        )

    fun searchTransactions(query: String, startDate: Long, endDate: Long, type: String): Flow<List<TransactionEntity>> =
        transactionDao.searchTransactions(query, startDate, endDate, type)

    fun getAllTimeIncome(): Flow<Double> =
        transactionDao.getAllTimeIncome()

    fun getAllTimeExpense(): Flow<Double> =
        transactionDao.getAllTimeExpense()

    suspend fun getAllRecurringTransactions(): List<TransactionEntity> =
        transactionDao.getAllRecurringTransactions()

    suspend fun disableRecurringChain(id: String, parentRecurringId: String? = null) {
        transactionDao.disableRecurringChain(id, parentRecurringId)
        val affected = transactionDao.getRecurringChain(id, parentRecurringId)
        affected.forEach { syncManager.pushTransaction(it) }
    }

    suspend fun findGeneratedTransactionForDate(parentId: String, startOfDay: Long, endOfDay: Long): TransactionEntity? =
        transactionDao.findGeneratedTransactionForDate(parentId, startOfDay, endOfDay)

    suspend fun insert(transaction: TransactionEntity): String {
        transactionDao.insert(transaction)
        syncManager.pushTransaction(transaction)
        return transaction.id
    }

    suspend fun update(transaction: TransactionEntity) {
        transactionDao.update(transaction)
        syncManager.pushTransaction(transaction)
    }

    suspend fun delete(transaction: TransactionEntity) {
        transactionDao.delete(transaction)
        syncManager.deleteTransaction(transaction)
    }

    suspend fun deleteById(id: String) {
        val transaction = transactionDao.getById(id)
        transactionDao.deleteById(id)
        if (transaction != null) {
            syncManager.deleteTransaction(transaction)
        }
    }

    suspend fun getById(id: String): TransactionEntity? =
        transactionDao.getById(id)

    suspend fun updateTransactionsCategory(oldCategoryId: String, newCategoryId: String) =
        transactionDao.updateTransactionsCategory(oldCategoryId, newCategoryId)

    suspend fun updateTransactionsCategoryAndSync(oldCategoryId: String, newCategoryId: String) {
        val affected = transactionDao.getByCategoryId(oldCategoryId)
        transactionDao.updateTransactionsCategory(oldCategoryId, newCategoryId)
        affected.forEach { tx ->
            syncManager.pushTransaction(tx.copy(categoryId = newCategoryId))
        }
    }

    suspend fun countTransactionsByCategory(categoryId: String): Int =
        transactionDao.countTransactionsByCategory(categoryId)

    suspend fun countExpensesForDaySync(startOfDay: Long, endOfDay: Long): Int =
        transactionDao.countExpensesForDaySync(startOfDay, endOfDay)
}
