package com.trackit.app.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trackit.app.data.local.PreferencesManager
import com.trackit.app.data.local.dao.AccountWithBalance
import com.trackit.app.data.local.entity.AccountEntity
import com.trackit.app.data.local.entity.AccountGroupEntity
import com.trackit.app.data.local.entity.AccountKind
import com.trackit.app.data.repository.AccountRepository
import com.trackit.app.data.repository.TransactionRepository
import com.trackit.app.data.repository.TransferPresentationHelper
import com.trackit.app.data.repository.TransferRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GroupedAccountsUi(
    val group: AccountGroupEntity,
    val accounts: List<AccountWithBalance>,
    val subtotal: Double
)

data class AccountsUiState(
    val isLoading: Boolean = true,
    val isExpenseOnlyMode: Boolean = false,
    val totalActiveBalance: Double = 0.0,
    val totalExpense: Double = 0.0,
    val groupedAccounts: List<GroupedAccountsUi> = emptyList(),
    val ungroupedAccounts: List<AccountWithBalance> = emptyList(),
    val allGroups: List<AccountGroupEntity> = emptyList(),
    val allRegularAccounts: List<AccountWithBalance> = emptyList(),
    val theyOweAccounts: List<AccountWithBalance> = emptyList(),
    val iOweAccounts: List<AccountWithBalance> = emptyList(),
    val settledDebtAccounts: List<AccountWithBalance> = emptyList(),
    val message: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val transferRepository: TransferRepository,
    private val transactionRepository: TransactionRepository,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountsUiState())
    val uiState: StateFlow<AccountsUiState> = _uiState.asStateFlow()

    init {
        observeData()
    }

    private fun observeData() {
        viewModelScope.launch {
            val isLoggedIn = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null
            accountRepository.ensureDefaultAccount(syncToCloud = !isLoggedIn)
            combine(
                accountRepository.getAllGroups(),
                accountRepository.getAllAccountsWithBalance(),
                preferencesManager.isExpenseOnlyMode,
                transactionRepository.getAllTransactions()
            ) { groups, allAccounts, expenseOnly, transactions ->
                val regularAccounts = allAccounts.filter { it.account.kind == AccountKind.REGULAR }
                val debtAccounts = allAccounts.filter { it.account.kind == AccountKind.DEBT }
                val totalActive = TransferPresentationHelper.calculateTotalActiveBalance(regularAccounts)
                val totalExpense = transactions
                    .filter { it.type == "EXPENSE" && it.transferId.isNullOrBlank() && !it.isAdjustment }
                    .sumOf { it.amount }

                val groupIds = groups.map { it.id }.toSet()
                val grouped = groups.map { group ->
                    val members = regularAccounts.filter { it.account.groupId == group.id }
                    GroupedAccountsUi(
                        group = group,
                        accounts = members,
                        subtotal = members.sumOf { it.totalBalance }
                    )
                }
                val ungrouped = regularAccounts.filter {
                    it.account.groupId == null || it.account.groupId !in groupIds
                }
                val (theyOwe, iOwe, settled) = TransferPresentationHelper.splitDebtAccounts(debtAccounts)

                AccountsUiState(
                    isLoading = false,
                    isExpenseOnlyMode = expenseOnly,
                    totalActiveBalance = totalActive,
                    totalExpense = totalExpense,
                    groupedAccounts = grouped,
                    ungroupedAccounts = ungrouped,
                    allGroups = groups,
                    allRegularAccounts = regularAccounts,
                    theyOweAccounts = theyOwe,
                    iOweAccounts = iOwe,
                    settledDebtAccounts = settled
                )
            }.collect { nextState ->
                _uiState.update { prev ->
                    nextState.copy(message = prev.message, errorMessage = prev.errorMessage)
                }
            }
        }
    }

    fun deleteAccount(accountId: String) {
        viewModelScope.launch {
            try {
                accountRepository.deleteAccount(accountId)
                _uiState.update { it.copy(message = "Dompet berhasil dihapus") }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Gagal menghapus dompet: ${e.message}") }
            }
        }
    }

    fun deleteGroup(groupId: String) {
        viewModelScope.launch {
            try {
                accountRepository.deleteGroup(groupId)
                _uiState.update { it.copy(message = "Grup dihapus. Dompet dipindahkan ke Tanpa Grup.") }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Gagal menghapus grup: ${e.message}") }
            }
        }
    }

    fun forgiveDebt(accountId: String) {
        viewModelScope.launch {
            try {
                transferRepository.forgiveDebtAccount(accountId)
                _uiState.update { it.copy(message = "Sisa hutang/piutang berhasil diikhlaskan") }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Gagal memproses: ${e.message}") }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(message = null, errorMessage = null) }
    }

    suspend fun getAccountById(id: String): AccountEntity? = accountRepository.getAccountById(id)
    suspend fun getAccountWithBalanceById(id: String): AccountWithBalance? = accountRepository.getAccountWithBalanceById(id)
    suspend fun getGroupById(id: String): AccountGroupEntity? = accountRepository.getGroupById(id)

    fun saveAccount(
        existingId: String?,
        name: String,
        initialBalance: Double,
        iconName: String,
        colorHex: String,
        groupId: String?,
        excludeFromAllAccounts: Boolean,
        kind: String,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) {
                _uiState.update { it.copy(errorMessage = "Nama dompet wajib diisi") }
                return@launch
            }
            try {
                if (existingId != null) {
                    val existing = accountRepository.getAccountById(existingId)
                    if (existing != null) {
                        accountRepository.updateAccount(
                            existing.copy(
                                name = trimmed,
                                initialBalance = initialBalance,
                                iconName = iconName,
                                colorHex = colorHex,
                                groupId = if (kind == AccountKind.DEBT) null else groupId,
                                excludeFromAllAccounts = if (kind == AccountKind.DEBT) true else excludeFromAllAccounts,
                                kind = kind
                            )
                        )
                    }
                } else {
                    val nextOrder = _uiState.value.allRegularAccounts.size +
                        _uiState.value.theyOweAccounts.size + _uiState.value.iOweAccounts.size
                    accountRepository.createAccount(
                        AccountEntity(
                            name = trimmed,
                            initialBalance = if (kind == AccountKind.DEBT) 0.0 else initialBalance,
                            iconName = if (kind == AccountKind.DEBT) "person" else iconName,
                            colorHex = if (kind == AccountKind.DEBT) "#6D4C41" else colorHex,
                            groupId = if (kind == AccountKind.DEBT) null else groupId,
                            sortOrder = nextOrder,
                            excludeFromAllAccounts = if (kind == AccountKind.DEBT) true else excludeFromAllAccounts,
                            kind = kind
                        )
                    )
                }
                onSaved()
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Gagal menyimpan dompet: ${e.message}") }
            }
        }
    }

    fun saveGroup(
        existingId: String?,
        name: String,
        memberAccountIds: List<String>,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) {
                _uiState.update { it.copy(errorMessage = "Nama grup wajib diisi") }
                return@launch
            }
            try {
                if (existingId != null) {
                    val existing = accountRepository.getGroupById(existingId)
                    if (existing != null) {
                        accountRepository.updateGroup(existing.copy(name = trimmed), memberAccountIds)
                    }
                } else {
                    accountRepository.createGroup(
                        AccountGroupEntity(
                            name = trimmed,
                            sortOrder = _uiState.value.allGroups.size
                        ),
                        memberAccountIds
                    )
                }
                onSaved()
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Gagal menyimpan grup: ${e.message}") }
            }
        }
    }

    fun adjustBalance(
        accountId: String,
        targetBalance: Double,
        note: String,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            try {
                val created = transferRepository.adjustBalance(
                    accountId = accountId,
                    targetBalance = targetBalance,
                    note = note
                )
                _uiState.update {
                    it.copy(
                        message = if (created != null) "Saldo berhasil disesuaikan" else "Saldo sudah sama"
                    )
                }
                onSaved()
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Gagal menyesuaikan saldo: ${e.message}") }
            }
        }
    }
}
