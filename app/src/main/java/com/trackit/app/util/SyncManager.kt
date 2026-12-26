package com.trackit.app.util

import android.content.Context
import android.util.Log
import com.trackit.app.data.local.PreferencesManager
import com.trackit.app.data.local.TrackItDatabase
import com.trackit.app.data.local.dao.AccountDao
import com.trackit.app.data.local.dao.AccountGroupDao
import com.trackit.app.data.local.dao.BudgetSettingDao
import com.trackit.app.data.local.dao.CategoryBudgetDao
import com.trackit.app.data.local.dao.CategoryDao
import com.trackit.app.data.local.dao.TransactionDao
import com.trackit.app.data.local.dao.TransferDao
import com.trackit.app.data.local.entity.AccountEntity
import com.trackit.app.data.local.entity.AccountGroupEntity
import com.trackit.app.data.local.entity.BudgetSettingEntity
import com.trackit.app.data.local.entity.CategoryBudgetEntity
import com.trackit.app.data.local.entity.CategoryEntity
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.local.entity.TransferEntity
import com.trackit.app.data.repository.AccessLevel
import com.trackit.app.data.repository.AuthRepository
import com.trackit.app.util.FirestoreMapper.toAccountEntity
import com.trackit.app.util.FirestoreMapper.toAccountGroupEntity
import com.trackit.app.util.FirestoreMapper.toBudgetSettingEntity
import com.trackit.app.util.FirestoreMapper.toCategoryBudgetEntity
import com.trackit.app.util.FirestoreMapper.toCategoryEntity
import com.trackit.app.util.FirestoreMapper.toFirestoreJson
import com.trackit.app.util.FirestoreMapper.toTransactionEntity
import com.trackit.app.util.FirestoreMapper.toTransferEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages synchronization between the local Room database and Firestore via REST.
 * Uses clean document IDs without profileId while remaining backward compatible
 * when reading legacy transaction/budget docs.
 */
@Singleton
class SyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: TrackItDatabase,
    private val preferencesManager: PreferencesManager,
    private val restClient: FirestoreRestClient,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val budgetSettingDao: BudgetSettingDao,
    private val categoryBudgetDao: CategoryBudgetDao,
    private val accountGroupDao: AccountGroupDao,
    private val accountDao: AccountDao,
    private val transferDao: TransferDao,
    private val authRepository: AuthRepository,
    private val syncPreferences: SyncPreferences
) {
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled sync coroutine error: ${throwable.message}", throwable)
        _isSyncing.value = false
    }
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private var syncJob: Job? = null

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    companion object {
        private const val TAG = "SyncManager"
    }

    suspend fun clearLocalData() {
        withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Clearing local database tables on logout...")
                database.clearAllTables()
                preferencesManager.setAccessLevel(AccessLevel.NONE)
                Log.d(TAG, "Local database reset successfully.")
            } catch (e: Exception) {
                Log.e(TAG, "Error clearing local data on logout: ${e.message}", e)
            }
        }
    }

    fun startSync() {
        if (syncJob?.isActive == true) return
        _isSyncing.value = true

        syncJob = syncScope.launch {
            try {
                if (!syncPreferences.isOnlineMode.first()) {
                    _isSyncing.value = false
                    return@launch
                }
                val userId = authRepository.currentUser?.uid ?: run {
                    _isSyncing.value = false
                    return@launch
                }

                Log.d(TAG, "Starting full pull sync for user ${userId.take(5)}...")
                val startTime = System.currentTimeMillis()

                // Phase 1: Independent parent entities (account_groups -> accounts, categories in parallel)
                val categoriesRestored = coroutineScope {
                    val deferredCategories = async { pullCategories(userId) }
                    val deferredAccountsChain = async {
                        pullAccountGroups(userId)
                        pullAccounts(userId)
                    }
                    val restoredCats = deferredCategories.await()
                    deferredAccountsChain.await()
                    restoredCats
                }

                if (!categoriesRestored) {
                    val localCategories = categoryDao.getAllCategoriesSync()
                    for (cat in localCategories) {
                        restClient.put("users/$userId/categories/${cat.id}", cat.toFirestoreJson())
                    }
                }

                // Phase 2: Transfers first, then dependent entities in parallel
                pullTransfers(userId)
                coroutineScope {
                    awaitAll(
                        async { pullTransactions(userId) },
                        async { pullBudgetSettings(userId) },
                        async { pullCategoryBudgets(userId) }
                    )
                }

                val elapsed = System.currentTimeMillis() - startTime
                syncPreferences.updateLastSyncTime()
                Log.d(TAG, "Full pull sync complete in ${elapsed}ms.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Full pull sync failed: ${e.message}", e)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun stopSync() {
        syncJob?.cancel()
    }

    // ======================= PULL: TRANSACTIONS =======================

    private suspend fun pullTransactions(userId: String) {
        val docs = restClient.listDocuments("users/$userId/transactions")
        Log.d(TAG, "Fetched ${docs.size} transactions from Firestore.")

        val localCategoryIds: Set<String> = try {
            categoryDao.getAllCategoriesSync().map { it.id }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
        val localAccountIds: Set<String> = try {
            accountDao.getAllAccountsSync().map { it.id }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
        val localTransferIds: Set<String> = try {
            transferDao.getAllTransfersSync().map { it.id }.toSet()
        } catch (e: Exception) {
            emptySet()
        }

        for (doc in docs) {
            val remote = doc.toTransactionEntity() ?: continue
            // Skip orphaned transfer legs whose parent transfer is missing locally (M-7)
            if (remote.transferId != null && !localTransferIds.contains(remote.transferId)) {
                Log.w(TAG, "Skipping orphaned transfer leg ${remote.id.take(6)} (transfer ${remote.transferId.take(6)} missing locally).")
                continue
            }
            var safeRemote = if (remote.categoryId != null && !localCategoryIds.contains(remote.categoryId)) {
                Log.w(TAG, "Category ${remote.categoryId} not found locally. Setting null for tx ${remote.id.take(6)}.")
                remote.copy(categoryId = null)
            } else {
                remote
            }
            if (safeRemote.accountId != null && !localAccountIds.contains(safeRemote.accountId)) {
                Log.w(TAG, "Account ${safeRemote.accountId} not found locally. Setting null for tx ${safeRemote.id.take(6)}.")
                safeRemote = safeRemote.copy(accountId = null)
            }

            try {
                // Backward-compatible deduplication: match by UUID first, then by createdAt
                // so legacy `${createdAt}_${profileId}` docs never duplicate locally.
                val existing = transactionDao.getById(safeRemote.id)
                    ?: transactionDao.getByCreatedAt(safeRemote.createdAt)
                if (existing != null) {
                    transactionDao.update(safeRemote.copy(id = existing.id))
                } else {
                    transactionDao.insert(safeRemote)
                }
            } catch (e: android.database.sqlite.SQLiteConstraintException) {
                try {
                    val fallback = safeRemote.copy(categoryId = null)
                    val existing = transactionDao.getById(fallback.id)
                        ?: transactionDao.getByCreatedAt(fallback.createdAt)
                    if (existing != null) {
                        transactionDao.update(fallback.copy(id = existing.id))
                    } else {
                        transactionDao.insert(fallback)
                    }
                } catch (e2: Exception) {
                    Log.e(TAG, "Skipping transaction ${safeRemote.id.take(6)}: ${e2.message}")
                }
            }
        }
    }

    // ======================= PUSH: TRANSACTIONS =======================

    fun pushTransaction(transaction: TransactionEntity) {
        syncScope.launch {
            val isOnline = syncPreferences.isOnlineMode.first()
            val userId = authRepository.currentUser?.uid
            if (!isOnline || userId == null) return@launch

            val docId = transaction.id
            val result = withTimeoutOrNull(15_000L) {
                val syncResult = restClient.put("users/$userId/transactions/$docId", transaction.toFirestoreJson())
                notifySyncSuccess(syncResult)
                syncResult
            }
            if (result == true) Log.d(TAG, "Sync SUCCESS for transaction: $docId")
            else Log.e(TAG, "Sync FAILED/TIMEOUT for transaction: $docId")
        }
    }

    fun deleteTransaction(transaction: TransactionEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val syncResult = restClient.delete("users/$userId/transactions/${transaction.id}")
            notifySyncSuccess(syncResult)
        }
    }

    // ======================= INITIAL SYNC =======================

    fun performInitialSync(userId: String, isNewRegistration: Boolean) {
        syncScope.launch {
            if (isNewRegistration) {
                Log.d(TAG, "Starting initial push for new user ${userId.take(5)}...")
                for (cat in categoryDao.getAllCategoriesSync()) {
                    notifySyncSuccess(restClient.put("users/$userId/categories/${cat.id}", cat.toFirestoreJson()))
                }
                for (group in accountGroupDao.getAllGroupsSync()) {
                    restClient.put("users/$userId/account_groups/${group.id}", group.toFirestoreJson())
                }
                for (account in accountDao.getAllAccountsSync()) {
                    restClient.put("users/$userId/accounts/${account.id}", account.toFirestoreJson())
                }
                for (transfer in transferDao.getAllTransfersSync()) {
                    restClient.put("users/$userId/transfers/${transfer.id}", transfer.toFirestoreJson())
                }
                val allTransactions = transactionDao.getAllTransactions().first()
                for (tx in allTransactions) {
                    restClient.put("users/$userId/transactions/${tx.id}", tx.toFirestoreJson())
                }
                budgetSettingDao.getBudgetSettingSync()?.let { setting ->
                    restClient.put(
                        "users/$userId/budget_settings/${BudgetSettingEntity.DEFAULT_ID}",
                        setting.toFirestoreJson()
                    )
                }
                val allCategoryBudgets = categoryBudgetDao.getAllBudgets().first()
                for (budget in allCategoryBudgets) {
                    restClient.put(
                        "users/$userId/category_budgets/${budget.categoryId}",
                        budget.toFirestoreJson()
                    )
                }
            } else {
                val remoteCategories = restClient.listDocuments("users/$userId/categories")
                if (remoteCategories.isEmpty()) {
                    for (cat in categoryDao.getAllCategoriesSync()) {
                        notifySyncSuccess(restClient.put("users/$userId/categories/${cat.id}", cat.toFirestoreJson()))
                    }
                }
                val remoteAccounts = restClient.listDocuments("users/$userId/accounts")
                if (remoteAccounts.isEmpty()) {
                    for (group in accountGroupDao.getAllGroupsSync()) {
                        restClient.put("users/$userId/account_groups/${group.id}", group.toFirestoreJson())
                    }
                    for (account in accountDao.getAllAccountsSync()) {
                        restClient.put("users/$userId/accounts/${account.id}", account.toFirestoreJson())
                    }
                }
            }
        }
    }

    // ======================= PULL: CATEGORIES =======================

    private suspend fun pullCategories(userId: String): Boolean {
        val docs = restClient.listDocuments("users/$userId/categories")
        Log.d(TAG, "Fetched ${docs.size} categories from Firestore.")
        if (docs.isEmpty()) return false

        for (doc in docs) {
            val docName = doc.optString("name", "")
            val docId = docName.substringAfterLast("/")
            if (docId.contains("_")) {
                restClient.delete("users/$userId/categories/$docId")
                continue
            }
            val remote = doc.toCategoryEntity() ?: continue
            val existingByName = categoryDao.getByName(remote.name)
            // Insert remote first so FK references remain valid during migration (C-2)
            categoryDao.insert(remote)
            if (existingByName != null && existingByName.id != remote.id) {
                transactionDao.updateTransactionsCategory(existingByName.id, remote.id)
                val oldBudget = categoryBudgetDao.getBudgetByCategorySync(existingByName.id)
                if (oldBudget != null) {
                    val existingRemoteBudget = categoryBudgetDao.getBudgetByCategorySync(remote.id)
                    if (existingRemoteBudget != null) {
                        categoryBudgetDao.delete(oldBudget)
                    } else {
                        categoryBudgetDao.migrateCategoryId(existingByName.id, remote.id)
                    }
                }
                categoryDao.delete(existingByName)
            }
        }
        return true
    }

    // ======================= PULL: BUDGET SETTINGS =======================

    private suspend fun pullBudgetSettings(userId: String) {
        val docs = restClient.listDocuments("users/$userId/budget_settings")
        Log.d(TAG, "Fetched ${docs.size} budget settings from Firestore.")
        // Prefer docId == "default", otherwise fall back to first legacy profile doc
        val preferred = docs.firstOrNull { it.optString("name").endsWith("/${BudgetSettingEntity.DEFAULT_ID}") }
            ?: docs.firstOrNull()
        val remote = preferred?.toBudgetSettingEntity() ?: return
        budgetSettingDao.insert(remote)
    }

    // ======================= PULL: CATEGORY BUDGETS =======================

    private suspend fun pullCategoryBudgets(userId: String) {
        val docs = restClient.listDocuments("users/$userId/category_budgets")
        Log.d(TAG, "Fetched ${docs.size} category budgets from Firestore.")
        for (doc in docs) {
            val docName = doc.optString("name", "")
            val docId = docName.substringAfterLast("/")
            if (docId.contains("_")) {
                restClient.delete("users/$userId/category_budgets/$docId")
                continue
            }
            val remote = doc.toCategoryBudgetEntity() ?: continue
            try {
                categoryBudgetDao.insert(remote)
            } catch (e: Exception) {
                Log.w(TAG, "Skipping category budget ${remote.categoryId}: ${e.message}")
            }
        }
    }

    // ======================= PUSH: CATEGORY =======================

    fun pushCategory(category: CategoryEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.put("users/$userId/categories/${category.id}", category.toFirestoreJson()))
        }
    }

    fun deleteCategory(category: CategoryEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.delete("users/$userId/categories/${category.id}"))
        }
    }

    // ======================= PUSH: BUDGET SETTING =======================

    fun pushBudgetSetting(budgetSetting: BudgetSettingEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(
                restClient.put(
                    "users/$userId/budget_settings/${BudgetSettingEntity.DEFAULT_ID}",
                    budgetSetting.toFirestoreJson()
                )
            )
        }
    }

    fun deleteBudgetSetting() {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.delete("users/$userId/budget_settings/${BudgetSettingEntity.DEFAULT_ID}"))
        }
    }

    // ======================= PUSH: CATEGORY BUDGET =======================

    fun pushCategoryBudget(budget: CategoryBudgetEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.put("users/$userId/category_budgets/${budget.categoryId}", budget.toFirestoreJson()))
        }
    }

    fun deleteCategoryBudget(budget: CategoryBudgetEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.delete("users/$userId/category_budgets/${budget.categoryId}"))
        }
    }

    // ======================= PULL / PUSH: ACCOUNT GROUPS =======================

    private suspend fun pullAccountGroups(userId: String) {
        val docs = restClient.listDocuments("users/$userId/account_groups")
        Log.d(TAG, "Fetched ${docs.size} account groups from Firestore.")
        for (doc in docs) {
            val remote = doc.toAccountGroupEntity() ?: continue
            val existing = accountGroupDao.getById(remote.id)
            if (existing == null || remote.updatedAt >= existing.updatedAt) {
                accountGroupDao.insert(remote)
            }
        }
    }

    fun pushAccountGroup(group: AccountGroupEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.put("users/$userId/account_groups/${group.id}", group.toFirestoreJson()))
        }
    }

    fun deleteAccountGroup(groupId: String) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.delete("users/$userId/account_groups/$groupId"))
        }
    }

    // ======================= PULL / PUSH: ACCOUNTS =======================

    private suspend fun pullAccounts(userId: String) {
        val docs = restClient.listDocuments("users/$userId/accounts")
        Log.d(TAG, "Fetched ${docs.size} accounts from Firestore.")
        val localGroupIds = try {
            accountGroupDao.getAllGroupsSync().map { it.id }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
        for (doc in docs) {
            val remote = doc.toAccountEntity() ?: continue
            val safeRemote = if (remote.groupId != null && !localGroupIds.contains(remote.groupId)) {
                remote.copy(groupId = null)
            } else {
                remote
            }
            val existing = accountDao.getById(safeRemote.id)
            if (existing == null || safeRemote.updatedAt >= existing.updatedAt) {
                accountDao.insert(safeRemote)
            }
        }
    }

    fun pushAccount(account: AccountEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.put("users/$userId/accounts/${account.id}", account.toFirestoreJson()))
        }
    }

    fun deleteAccount(accountId: String) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.delete("users/$userId/accounts/$accountId"))
        }
    }

    // ======================= PULL / PUSH: TRANSFERS =======================

    private suspend fun pullTransfers(userId: String) {
        val docs = restClient.listDocuments("users/$userId/transfers")
        Log.d(TAG, "Fetched ${docs.size} transfers from Firestore.")
        val localAccountIds = try {
            accountDao.getAllAccountsSync().map { it.id }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
        for (doc in docs) {
            val remote = doc.toTransferEntity() ?: continue
            if (!localAccountIds.contains(remote.fromAccountId) || !localAccountIds.contains(remote.toAccountId)) {
                Log.w(TAG, "Skipping transfer ${remote.id.take(6)} because linked account missing locally.")
                continue
            }
            val existing = transferDao.getById(remote.id)
            if (existing == null || remote.updatedAt >= existing.updatedAt) {
                transferDao.insert(remote)
            }
        }
    }

    fun pushTransfer(transfer: TransferEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.put("users/$userId/transfers/${transfer.id}", transfer.toFirestoreJson()))
        }
    }

    fun deleteTransfer(transferId: String) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            notifySyncSuccess(restClient.delete("users/$userId/transfers/$transferId"))
        }
    }

    private suspend fun notifySyncSuccess(result: Boolean?) {
        if (result == true) {
            syncPreferences.updateLastSyncTime()
        }
    }
}
