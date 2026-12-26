package com.trackit.app.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trackit.app.data.local.PreferencesManager
import com.trackit.app.data.repository.AccountRepository
import com.trackit.app.data.repository.CategoryRepository
import com.trackit.app.data.repository.TransactionRepository
import com.trackit.app.data.repository.TransferPresentationHelper
import com.trackit.app.data.repository.TransferRepository
import com.trackit.app.ui.dashboard.TransactionWithCategory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val selectedType: String = "ALL", // "ALL", "EXPENSE", "INCOME"
    val searchResults: List<TransactionWithCategory> = emptyList(),
    val totalExpense: Double = 0.0,
    val totalIncome: Double = 0.0,
    val isSearching: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchTransactionViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val accountRepository: AccountRepository,
    private val transferRepository: TransferRepository,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _selectedType = MutableStateFlow("ALL")
    val selectedType: StateFlow<String> = _selectedType.asStateFlow()

    val uiState: StateFlow<SearchUiState> = combine(
        _query,
        _selectedType
    ) { rawQuery, type ->
        Pair(rawQuery, type)
    }.flatMapLatest { (rawQuery, type) ->
        val trimmedQuery = rawQuery.trim()
        if (trimmedQuery.isEmpty()) {
            flowOf(
                SearchUiState(
                    query = rawQuery,
                    selectedType = type,
                    searchResults = emptyList(),
                    isSearching = false
                )
            )
        } else {
            combine(
                transactionRepository.searchTransactions(
                    query = trimmedQuery,
                    startDate = 0L,
                    endDate = 0L,
                    type = type
                ),
                categoryRepository.getAllCategories(),
                accountRepository.getAllAccounts()
            ) { txList, categories, accounts ->
                val catMap = categories.associateBy { it.id }
                val accountMap = accounts.associateBy { it.id }
                val pairMap = TransferPresentationHelper.mapTransferPairs(txList)
                val dedupedList = TransferPresentationHelper.dedupeTransferPairs(txList)

                val results = dedupedList.map { tx ->
                    val tId = tx.transferId
                    if (!tId.isNullOrBlank()) {
                        val pair = pairMap[tId]
                        val fromName = pair?.outgoingLeg?.accountId?.let { accountMap[it]?.name } ?: "Akun"
                        val toName = pair?.incomingLeg?.accountId?.let { accountMap[it]?.name } ?: "Akun"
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
                            category = tx.categoryId?.let { catMap[it] },
                            accountName = tx.accountId?.let { accountMap[it]?.name }
                        )
                    }
                }
                val expenseSum = results
                    .filter { it.transaction.type == "EXPENSE" && it.transaction.transferId == null && !it.transaction.isAdjustment }
                    .sumOf { it.transaction.amount }
                val incomeSum = results
                    .filter { it.transaction.type == "INCOME" && it.transaction.transferId == null && !it.transaction.isAdjustment }
                    .sumOf { it.transaction.amount }

                SearchUiState(
                    query = rawQuery,
                    selectedType = type,
                    searchResults = results,
                    totalExpense = expenseSum,
                    totalIncome = incomeSum,
                    isSearching = false
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SearchUiState()
    )

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
    }

    fun onTypeChange(newType: String) {
        _selectedType.value = newType
    }

    fun clearQuery() {
        _query.value = ""
    }

    fun deleteTransaction(transactionId: String) {
        viewModelScope.launch {
            val tx = transactionRepository.getById(transactionId)
            val tId = tx?.transferId
            if (!tId.isNullOrBlank()) {
                transferRepository.deleteTransfer(tId)
            } else {
                transactionRepository.deleteById(transactionId)
            }
        }
    }
}
