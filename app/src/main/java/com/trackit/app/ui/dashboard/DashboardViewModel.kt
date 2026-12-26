package com.trackit.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trackit.app.data.local.PreferencesManager
import com.trackit.app.data.local.entity.CategoryEntity
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.repository.AccountRepository
import com.trackit.app.data.repository.BudgetRepository
import com.trackit.app.data.repository.CategoryRepository
import com.trackit.app.data.repository.TransactionRepository
import com.trackit.app.data.repository.TransferPresentationHelper
import com.trackit.app.data.repository.TransferRepository
import com.trackit.app.util.DateUtils
import com.trackit.app.util.SyncManager
import com.trackit.app.util.SyncPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

data class DashboardUiState(
    val totalSpent: Double = 0.0,
    val totalIncome: Double = 0.0,
    val allTimeBalance: Double = 0.0,
    val monthlyBudget: Double = 0.0,
    val budgetRemaining: Double = 0.0,
    val recentTransactions: List<TransactionWithCategory> = emptyList(),
    val isLoading: Boolean = true,
    val lastSyncTime: Long = System.currentTimeMillis(),
    val selectedMonthMillis: Long = System.currentTimeMillis(),
    val isExpenseOnlyMode: Boolean = false,
    val isSyncing: Boolean = false
)

data class TransactionWithCategory(
    val transaction: TransactionEntity,
    val category: CategoryEntity?,
    val transferLabel: String? = null,
    val transferFee: Double = 0.0,
    val accountName: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val budgetRepository: BudgetRepository,
    private val accountRepository: AccountRepository,
    private val transferRepository: TransferRepository,
    private val preferencesManager: PreferencesManager,
    private val syncPreferences: SyncPreferences,
    private val syncManager: SyncManager
) : ViewModel() {

    private val _selectedMonth = MutableStateFlow(System.currentTimeMillis())
    val selectedMonth: StateFlow<Long> = _selectedMonth.asStateFlow()

    private val _uiState = MutableStateFlow(DashboardUiState(isSyncing = syncManager.isSyncing.value))
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        loadDashboardData()
        loadExpenseOnlyMode()
        observeSyncState()
    }

    private fun observeSyncState() {
        viewModelScope.launch {
            syncManager.isSyncing.collect { syncing ->
                _uiState.update { it.copy(isSyncing = syncing) }
            }
        }
    }

    private fun loadExpenseOnlyMode() {
        viewModelScope.launch {
            preferencesManager.isExpenseOnlyMode.collect { enabled ->
                _uiState.update { it.copy(isExpenseOnlyMode = enabled) }
            }
        }
    }

    private fun loadDashboardData() {
        viewModelScope.launch {
            val analyticsFlags = combine(
                preferencesManager.includeTransfersInAnalytics,
                preferencesManager.includeAdjustmentsInAnalytics,
                preferencesManager.includeDebtInAnalytics
            ) { incTransfers, incAdjustments, incDebt ->
                Triple(incTransfers, incAdjustments, incDebt)
            }.distinctUntilChanged()

            combine(_selectedMonth, analyticsFlags) { monthMillis, flags ->
                Pair(monthMillis, flags)
            }.flatMapLatest { (monthMillis, flags) ->
                val (incTransfers, incAdjustments, incDebt) = flags
                val cal = Calendar.getInstance().apply { timeInMillis = monthMillis }
                val startOfMonth = DateUtils.getStartOfMonth(cal)
                val endOfMonth = DateUtils.getEndOfMonth(cal)

                val monthlyStream = combine(
                    transactionRepository.getTotalSpentInMonth(
                        startOfMonth, endOfMonth, incTransfers, incAdjustments, incDebt
                    ),
                    transactionRepository.getTotalIncomeInMonth(
                        startOfMonth, endOfMonth, incTransfers, incAdjustments, incDebt
                    ),
                    budgetRepository.getBudgetSetting(),
                    transactionRepository.getTransactionsByMonth(startOfMonth, endOfMonth),
                    categoryRepository.getAllCategories()
                ) { params -> params }

                val accountAndSyncStream = combine(
                    accountRepository.getAllAccountsWithBalance(),
                    transactionRepository.getAllTimeIncome(),
                    transactionRepository.getAllTimeExpense(),
                    syncPreferences.lastSyncTime.distinctUntilChanged()
                ) { accounts, income, expense, syncTime ->
                    Pair(accounts, Triple(income, expense, syncTime))
                }

                combine(monthlyStream, accountAndSyncStream) { params, (accounts, allTimeData) ->
                    val totalSpent = params[0] as Double
                    val totalIncome = params[1] as Double
                    @Suppress("UNCHECKED_CAST")
                    val budgetSetting = params[2] as? com.trackit.app.data.local.entity.BudgetSettingEntity
                    @Suppress("UNCHECKED_CAST")
                    val rawTransactions = params[3] as List<TransactionEntity>
                    @Suppress("UNCHECKED_CAST")
                    val categories = params[4] as List<CategoryEntity>

                    val categoryMap = categories.associateBy { it.id }
                    val accountMap = accounts.associateBy { it.account.id }
                    val budget = budgetSetting?.monthlyBudget ?: 0.0

                    val allTimeBalance = if (accounts.isNotEmpty()) {
                        TransferPresentationHelper.calculateTotalActiveBalance(accounts)
                    } else {
                        allTimeData.first - allTimeData.second
                    }
                    val storedSyncTime = allTimeData.third
                    val syncTime = if (storedSyncTime > 0) storedSyncTime else (rawTransactions.maxOfOrNull { it.createdAt } ?: System.currentTimeMillis())

                    val pairMap = TransferPresentationHelper.mapTransferPairs(rawTransactions)
                    val dedupedTransactions = TransferPresentationHelper.dedupeTransferPairs(rawTransactions)

                    DashboardUiState(
                        totalSpent = totalSpent,
                        totalIncome = totalIncome,
                        allTimeBalance = allTimeBalance,
                        monthlyBudget = budget,
                        budgetRemaining = if (budget > 0) budget - totalSpent else 0.0,
                        recentTransactions = dedupedTransactions.map { tx ->
                            val tId = tx.transferId
                            if (!tId.isNullOrBlank()) {
                                val pair = pairMap[tId]
                                val fromName = pair?.outgoingLeg?.accountId?.let { accountMap[it]?.account?.name } ?: "Akun"
                                val toName = pair?.incomingLeg?.accountId?.let { accountMap[it]?.account?.name } ?: "Akun"
                                val fee = if (pair?.outgoingLeg != null && pair.incomingLeg != null) {
                                    TransferPresentationHelper.calculateTransferFee(
                                        pair.outgoingLeg.amount,
                                        pair.incomingLeg.amount
                                    )
                                } else 0.0
                                TransactionWithCategory(
                                    transaction = tx,
                                    category = null,
                                    transferLabel = "$fromName → $toName",
                                    transferFee = fee,
                                    accountName = fromName
                                )
                            } else {
                                TransactionWithCategory(
                                    transaction = tx,
                                    category = tx.categoryId?.let { categoryMap[it] },
                                    accountName = tx.accountId?.let { accountMap[it]?.account?.name }
                                )
                            }
                        },
                        isLoading = false,
                        lastSyncTime = syncTime,
                        selectedMonthMillis = _selectedMonth.value,
                        isExpenseOnlyMode = _uiState.value.isExpenseOnlyMode
                    )
                }
            }.collect { state ->
                _uiState.value = state.copy(
                    isSyncing = _uiState.value.isSyncing,
                    isExpenseOnlyMode = _uiState.value.isExpenseOnlyMode
                )
            }
        }
    }

    fun navigateToPreviousMonth() {
        val cal = Calendar.getInstance().apply { timeInMillis = _selectedMonth.value }
        cal.add(Calendar.MONTH, -1)
        _selectedMonth.value = cal.timeInMillis
    }

    fun navigateToNextMonth() {
        val cal = Calendar.getInstance().apply { timeInMillis = _selectedMonth.value }
        cal.add(Calendar.MONTH, 1)
        _selectedMonth.value = cal.timeInMillis
    }

    fun isCurrentMonth(): Boolean {
        val now = Calendar.getInstance()
        val sel = Calendar.getInstance().apply { timeInMillis = _selectedMonth.value }
        return now.get(Calendar.YEAR) == sel.get(Calendar.YEAR) &&
               now.get(Calendar.MONTH) == sel.get(Calendar.MONTH)
    }

    fun deleteTransaction(transactionId: String) {
        viewModelScope.launch {
            val tx = transactionRepository.getById(transactionId)
            val transferId = tx?.transferId
            if (!transferId.isNullOrBlank()) {
                transferRepository.deleteTransfer(transferId)
            } else {
                transactionRepository.deleteById(transactionId)
            }
        }
    }
}
