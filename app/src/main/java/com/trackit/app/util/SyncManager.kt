package com.trackit.app.util

import android.content.Context
import android.util.Log
import com.trackit.app.data.local.dao.BudgetSettingDao
import com.trackit.app.data.local.dao.CategoryBudgetDao
import com.trackit.app.data.local.dao.CategoryDao
import com.trackit.app.data.local.dao.ProfileDao
import com.trackit.app.data.local.dao.TransactionDao
import com.trackit.app.data.local.entity.BudgetSettingEntity
import com.trackit.app.data.local.entity.CategoryBudgetEntity
import com.trackit.app.data.local.entity.CategoryEntity
import com.trackit.app.data.local.entity.ProfileEntity
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.repository.AccessLevel
import com.trackit.app.data.repository.AuthRepository
import com.trackit.app.util.FirestoreMapper.toCategoryBudgetEntity
import com.trackit.app.util.FirestoreMapper.toCategoryEntity
import com.trackit.app.util.FirestoreMapper.toBudgetSettingEntity
import com.trackit.app.util.FirestoreMapper.toFirestoreJson
import com.trackit.app.util.FirestoreMapper.toProfileEntity
import com.trackit.app.util.FirestoreMapper.toTransactionEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

import com.trackit.app.data.local.TrackItDatabase
import com.trackit.app.data.local.PreferencesManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Manages synchronization between the local Room database and Firestore.
 * Uses FirestoreRestClient (HTTP/REST) instead of the gRPC-based Firebase SDK
 * to bypass network-level gRPC blocks.
 */
@Singleton
class SyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: TrackItDatabase,
    private val preferencesManager: PreferencesManager,
    private val restClient: FirestoreRestClient,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val budgetSettingDao: BudgetSettingDao,
    private val categoryBudgetDao: CategoryBudgetDao,
    private val authRepository: AuthRepository,
    private val syncPreferences: SyncPreferences
) {
    private val syncScope = CoroutineScope(Dispatchers.IO)
    private var syncJob: Job? = null

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    companion object {
        private const val TAG = "SyncManager"
    }

    /**
     * Clears all local Room database tables on logout.
     * Prevents user data leak when switching/logging out accounts.
     */
    suspend fun clearLocalData() {
        withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Clearing local database tables on logout...")
                database.clearAllTables()
                preferencesManager.setActiveProfileId(0L)
                preferencesManager.setAccessLevel(AccessLevel.NONE)
                Log.d(TAG, "Local database reset successfully.")
            } catch (e: Exception) {
                Log.e(TAG, "Error clearing local data on logout: ${e.message}", e)
            }
        }
    }

    /**
     * Called when app starts or online mode is enabled.
     * Pulls ALL data from Firestore via REST and merges into local Room DB.
     * Covers Transactions, Categories, Profiles, and Budget Settings.
     *
     * IMPORTANT: _isSyncing is set to true SYNCHRONOUSLY before the coroutine launches
     * so that any observer (e.g. the nav smart router) immediately sees isSyncing=true
     * and waits â€” preventing premature "no profiles" redirects before Firestore data lands.
     */
    fun startSync() {
        if (syncJob?.isActive == true) return

        // Set syncing flag synchronously before the coroutine starts.
        // This prevents the race window where isSyncing=false while the coroutine
        // is scheduled but hasn't run yet.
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

                Log.d(TAG, "Starting full parallel pull sync for user ${userId.take(5)}...")
                val startTime = System.currentTimeMillis()

                // Phase 1: Parent / Independent entities in parallel
                val profilesRestored = coroutineScope {
                    val deferredProfiles = async { pullProfilesAndUpdateActive(userId) }
                    val deferredCategories = async { pullCategories(userId) }

                    val restored = deferredProfiles.await()
                    deferredCategories.await()
                    restored
                }

                // If Firestore had no profiles (never pushed), push local defaults now
                // so the next login can restore them properly.
                if (!profilesRestored) {
                    Log.d(TAG, "No profiles in Firestore â€” pushing local defaults for backup.")
                    val localProfiles = profileDao.getAllProfilesSync()
                    for (profile in localProfiles) {
                        restClient.put("users/$userId/profiles/${profile.id}", profile.toFirestoreJson())
                    }
                    val localCategories = categoryDao.getAllCategoriesSync()
                    for (cat in localCategories) {
                        restClient.put("users/$userId/categories/${cat.id}", cat.toFirestoreJson())
                    }
                }

                // Phase 2: All Dependent entities in parallel
                coroutineScope {
                    awaitAll(
                        async { pullTransactions(userId) },
                        async { pullBudgetSettings(userId) },
                        async { pullCategoryBudgets(userId) }
                    )
                }

                val elapsed = System.currentTimeMillis() - startTime
                syncPreferences.updateLastSyncTime()
                Log.d(TAG, "Full parallel pull sync complete in ${elapsed}ms.")
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun stopSync() {
        syncJob?.cancel()
    }

    // â”€â”€ Private pull helpers â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    private suspend fun pullTransactions(userId: String) {
        val docs = restClient.listDocuments("users/$userId/transactions")
        Log.d(TAG, "Fetched ${docs.size} transactions from Firestore.")

        // Load locally available categoryIds for FK safety check
        val localCategoryIds: Set<String> = try {
            categoryDao.getAllCategoriesSync().map { it.id }.toSet()
        } catch (e: Exception) {
            emptySet()
        }

        for (doc in docs) {
            val remote = doc.toTransactionEntity() ?: continue

            // Defensive: if referenced categoryId doesn't exist locally yet,
            // set it to null to avoid FOREIGN KEY constraint crash.
            // Room has onDelete = SET_NULL for this FK anyway.
            val safeRemote = if (remote.categoryId != null && !localCategoryIds.contains(remote.categoryId)) {
                Log.w(TAG, "Category ${remote.categoryId} not found locally. Setting null for tx ${remote.id.take(6)}.")
                remote.copy(categoryId = null)
            } else {
                remote
            }

            try {
                val existing = transactionDao.getByCreatedAt(safeRemote.createdAt)
                if (existing != null) {
                    transactionDao.update(safeRemote.copy(id = existing.id))
                } else {
                    transactionDao.insert(safeRemote)
                }
            } catch (e: android.database.sqlite.SQLiteConstraintException) {
                // FK violation still happened â€” insert without category as fallback
                Log.e(TAG, "FK constraint for tx ${safeRemote.id.take(6)}, retrying with null categoryId. Error: ${e.message}")
                try {
                    val fallback = safeRemote.copy(categoryId = null)
                    val existing = transactionDao.getByCreatedAt(fallback.createdAt)
                    if (existing != null) {
                        transactionDao.update(fallback.copy(id = existing.id))
                    } else {
                        transactionDao.insert(fallback)
                    }
                } catch (e2: Exception) {
                    Log.e(TAG, "Skipping transaction ${safeRemote.id.take(6)} after double failure: ${e2.message}")
                }
            }
        }
    }


    // ======================= PUSH: TRANSACTIONS =======================

    fun pushTransaction(transaction: TransactionEntity) {
        syncScope.launch {
            val isOnline = syncPreferences.isOnlineMode.first()
            val userId = authRepository.currentUser?.uid
            Log.d(TAG, "Sync Start: online=$isOnline, uid=${userId?.take(5)}")
            if (!isOnline) { Log.d(TAG, "Sync Aborted: isOnlineMode is false"); return@launch }
            if (userId == null) { Log.d(TAG, "Sync Aborted: userId is null"); return@launch }

            val docId = "${transaction.createdAt}_${transaction.profileId}"
            val result = withTimeoutOrNull(15_000L) {
                val syncResult = restClient.put("users/$userId/transactions/$docId", transaction.toFirestoreJson())
                notifySyncSuccess(syncResult)
                syncResult
            }
            when {
                result == null -> Log.e(TAG, "Sync TIMEOUT for transaction: $docId")
                result -> Log.d(TAG, "Sync SUCCESS for transaction: $docId")
                else -> Log.e(TAG, "Sync FAILED for transaction: $docId")
            }
        }
    }

    fun deleteTransaction(transaction: TransactionEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val docId = "${transaction.createdAt}_${transaction.profileId}"
            val syncResult = restClient.delete("users/$userId/transactions/$docId")
            notifySyncSuccess(syncResult)
            syncResult
        }
    }

    // ======================= INITIAL SYNC (PUSH LOCAL â†’ REMOTE) =======================

    /**
     * Called ONLY after a NEW REGISTRATION (not on subsequent logins).
     * Pushes all local transactions to Firestore for the first time.
     *
     * On login from a second device, this must NOT be called to avoid
     * overwriting cloud data from the first device.
     *
     * Uses explicit userId to avoid race condition with AuthRepository state.
     *
     * @param userId  The Firebase UID of the authenticated user.
     * @param isNewRegistration  Set to true only when the account was just created.
     *                           Pass false for existing-account logins.
     */
    fun performInitialSync(userId: String, isNewRegistration: Boolean) {
        syncScope.launch {
            if (isNewRegistration) {
                Log.d(TAG, "Starting initial push for new user ${userId.take(5)}...")
                // New account: push all local data up to Firestore for the first time.
                val allProfiles = profileDao.getAllProfilesSync()
                for (profile in allProfiles) {
                    val syncResult = restClient.put("users/$userId/profiles/${profile.id}", profile.toFirestoreJson())
                    notifySyncSuccess(syncResult)
                    syncResult
                }
                val allCategories = categoryDao.getAllCategoriesSync()
                for (cat in allCategories) {
                    val syncResult = restClient.put("users/$userId/categories/${cat.id}", cat.toFirestoreJson())
                    notifySyncSuccess(syncResult)
                    syncResult
                }
                val allTransactions = transactionDao.getAllTransactionsAllProfiles().first()
                var successCount = 0
                for (transaction in allTransactions) {
                    val docId = "${transaction.createdAt}_${transaction.profileId}"
                    val ok = restClient.put("users/$userId/transactions/$docId", transaction.toFirestoreJson())
                    if (ok) successCount++
                }
                Log.d(TAG, "Initial push done. $successCount/${allTransactions.size} transactions pushed.")
            } else {
                // Existing account login: only push profiles & categories if they're
                // missing in Firestore (first-ever online login for this user).
                // This ensures next logout+login can restore them.
                val remoteProfiles = restClient.listDocuments("users/$userId/profiles")
                if (remoteProfiles.isEmpty()) {
                    Log.d(TAG, "Existing account has no Firestore profiles â€” pushing local data as initial backup.")
                    val allProfiles = profileDao.getAllProfilesSync()
                    for (profile in allProfiles) {
                        val syncResult = restClient.put("users/$userId/profiles/${profile.id}", profile.toFirestoreJson())
                        notifySyncSuccess(syncResult)
                        syncResult
                    }
                    val allCategories = categoryDao.getAllCategoriesSync()
                    for (cat in allCategories) {
                        val syncResult = restClient.put("users/$userId/categories/${cat.id}", cat.toFirestoreJson())
                        notifySyncSuccess(syncResult)
                        syncResult
                    }
                    Log.d(TAG, "Initial backup of profiles & categories done.")
                } else {
                    Log.d(TAG, "performInitialSync skipped â€” profiles already in Firestore.")
                }
            }
        }
    }

    // ======================= PULL: PROFILES =======================

    /**
     * Pulls profiles from Firestore. If remote profiles exist, updates activeProfileId
     * in DataStore to match the first remote profile (fixes mismatch after account switch).
     * Returns true if at least one profile was restored from Firestore.
     */
    private suspend fun pullProfilesAndUpdateActive(userId: String): Boolean {
        val docs = restClient.listDocuments("users/$userId/profiles")
        Log.d(TAG, "Fetched ${docs.size} profiles from Firestore.")
        if (docs.isEmpty()) return false

        for (doc in docs) {
            val remote = doc.toProfileEntity() ?: continue
            val existing = profileDao.getProfileById(remote.id)
            if (existing != null) {
                profileDao.update(remote)
            } else {
                profileDao.insert(remote)
            }
        }

        // After restoring profiles, set the activeProfileId to the first remote profile.
        // This fixes the case where clearLocalData() seeded a new default profile with
        // a different autoincrement ID, causing transactions to appear empty.
        val firstRemote = docs.firstOrNull()?.toProfileEntity()
        if (firstRemote != null) {
            Log.d(TAG, "Setting activeProfileId to ${firstRemote.id} from Firestore restore.")
            preferencesManager.setActiveProfileId(firstRemote.id)
        }
        return true
    }

    // ======================= PULL: CATEGORIES =======================

    private suspend fun pullCategories(userId: String) {
        val docs = restClient.listDocuments("users/$userId/categories")
        Log.d(TAG, "Fetched ${docs.size} categories from Firestore.")
        for (doc in docs) {
            val docName = doc.optString("name", "")
            val docId = docName.substringAfterLast("/")
            
            // Self-heal: Delete malformed duplicates from Firestore
            if (docId.contains("_")) {
                Log.d(TAG, "Cleaning up legacy duplicate category doc: $docId")
                val syncResult = restClient.delete("users/$userId/categories/$docId")
                notifySyncSuccess(syncResult)
                syncResult
                continue
            }

            val remote = doc.toCategoryEntity() ?: continue
            
            // Delete matching local default to preserve the remote UUID
            val existingByName = categoryDao.getByNameAndProfile(remote.name, remote.profileId)
            if (existingByName != null && existingByName.id != remote.id) {
                categoryDao.delete(existingByName)
            }
            
            // Insert or replace based on the correct UUID
            categoryDao.insert(remote)
        }
    }

    // ======================= PULL: BUDGET SETTINGS =======================

    private suspend fun pullBudgetSettings(userId: String) {
        val docs = restClient.listDocuments("users/$userId/budget_settings")
        Log.d(TAG, "Fetched ${docs.size} budget settings from Firestore.")
        for (doc in docs) {
            val remote = doc.toBudgetSettingEntity() ?: continue
            budgetSettingDao.insert(remote)
        }
    }

    // ======================= PULL: CATEGORY BUDGETS =======================

    private suspend fun pullCategoryBudgets(userId: String) {
        val docs = restClient.listDocuments("users/$userId/category_budgets")
        Log.d(TAG, "Fetched ${docs.size} category budgets from Firestore.")
        for (doc in docs) {
            val docName = doc.optString("name", "")
            val docId = docName.substringAfterLast("/")
            
            if (docId.contains("_")) {
                Log.d(TAG, "Cleaning up legacy duplicate budget doc: $docId")
                val syncResult = restClient.delete("users/$userId/category_budgets/$docId")
                notifySyncSuccess(syncResult)
                syncResult
                continue
            }

            val remote = doc.toCategoryBudgetEntity() ?: continue
            categoryBudgetDao.insert(remote)
        }
    }


    // ======================= PUSH: PROFILE =======================

    fun pushProfile(profile: ProfileEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val syncResult = restClient.put("users/$userId/profiles/${profile.id}", profile.toFirestoreJson())
            notifySyncSuccess(syncResult)
            syncResult
        }
    }

    fun deleteProfile(profile: ProfileEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val syncResult = restClient.delete("users/$userId/profiles/${profile.id}")
            notifySyncSuccess(syncResult)
            syncResult
        }
    }

    // ======================= PUSH: CATEGORY =======================

    fun pushCategory(category: CategoryEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val docId = category.id
            val syncResult = restClient.put("users/$userId/categories/$docId", category.toFirestoreJson())
            notifySyncSuccess(syncResult)
            syncResult
        }
    }

    fun deleteCategory(category: CategoryEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val docId = category.id
            val syncResult = restClient.delete("users/$userId/categories/$docId")
            notifySyncSuccess(syncResult)
            syncResult
        }
    }

    // ======================= PUSH: BUDGET SETTING =======================

    fun pushBudgetSetting(budgetSetting: BudgetSettingEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val syncResult = restClient.put("users/$userId/budget_settings/${budgetSetting.profileId}", budgetSetting.toFirestoreJson())
            notifySyncSuccess(syncResult)
            syncResult
        }
    }

    fun deleteBudgetSetting(profileId: Long) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val syncResult = restClient.delete("users/$userId/budget_settings/$profileId")
            notifySyncSuccess(syncResult)
            syncResult
        }
    }

    // ======================= PUSH: CATEGORY BUDGET =======================

    fun pushCategoryBudget(budget: CategoryBudgetEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val docId = budget.categoryId
            val syncResult = restClient.put("users/$userId/category_budgets/$docId", budget.toFirestoreJson())
            notifySyncSuccess(syncResult)
            syncResult
        }
    }

    fun deleteCategoryBudget(budget: CategoryBudgetEntity) {
        syncScope.launch {
            if (!syncPreferences.isOnlineMode.first()) return@launch
            val userId = authRepository.currentUser?.uid ?: return@launch
            val docId = budget.categoryId
            val syncResult = restClient.delete("users/$userId/category_budgets/$docId")
            notifySyncSuccess(syncResult)
            syncResult
        }
    }

    private suspend fun notifySyncSuccess(result: Boolean?) {
        if (result == true) {
            syncPreferences.updateLastSyncTime()
        }
    }
}
