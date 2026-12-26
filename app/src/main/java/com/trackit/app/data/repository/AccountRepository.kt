package com.trackit.app.data.repository

import androidx.room.withTransaction
import com.trackit.app.data.local.TrackItDatabase
import com.trackit.app.data.local.dao.AccountDao
import com.trackit.app.data.local.dao.AccountGroupDao
import com.trackit.app.data.local.dao.AccountWithBalance
import com.trackit.app.data.local.dao.TransactionDao
import com.trackit.app.data.local.dao.TransferDao
import com.trackit.app.data.local.entity.AccountEntity
import com.trackit.app.data.local.entity.AccountGroupEntity
import com.trackit.app.data.local.entity.AccountKind
import com.trackit.app.util.SyncManager
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepository @Inject constructor(
    private val database: TrackItDatabase,
    private val accountDao: AccountDao,
    private val accountGroupDao: AccountGroupDao,
    private val transferDao: TransferDao,
    private val transactionDao: TransactionDao,
    private val syncManager: SyncManager
) {
    fun getAllGroups(): Flow<List<AccountGroupEntity>> =
        accountGroupDao.getAllGroups()

    fun getAllAccounts(): Flow<List<AccountEntity>> =
        accountDao.getAllAccounts()

    fun getAllAccountsWithBalance(): Flow<List<AccountWithBalance>> =
        accountDao.getAllAccountsWithBalance()

    fun getAccountsWithBalanceByKind(kind: String): Flow<List<AccountWithBalance>> =
        accountDao.getAccountsWithBalanceByKind(kind)

    suspend fun getAccountById(id: String): AccountEntity? =
        accountDao.getById(id)

    suspend fun getAccountWithBalanceById(id: String): AccountWithBalance? =
        accountDao.getAccountWithBalanceById(id)

    suspend fun getGroupById(id: String): AccountGroupEntity? =
        accountGroupDao.getById(id)

    suspend fun ensureDefaultAccount(syncToCloud: Boolean = true): AccountEntity {
        val existing = accountDao.getAllAccountsSync()
        existing.firstOrNull { it.kind == AccountKind.REGULAR }?.let { return it }

        val now = System.currentTimeMillis()
        val defaultAccount = AccountEntity(
            id = "default_cash_1",
            name = "Tunai",
            currency = "IDR",
            initialBalance = 0.0,
            iconName = "payments",
            colorHex = "#2E7D32",
            kind = AccountKind.REGULAR,
            sortOrder = 0,
            createdAt = now,
            updatedAt = now
        )
        accountDao.insert(defaultAccount)
        if (syncToCloud) {
            syncManager.pushAccount(defaultAccount)
        }
        return defaultAccount
    }

    suspend fun createAccount(account: AccountEntity): AccountEntity {
        val now = System.currentTimeMillis()
        val newAccount = account.copy(createdAt = now, updatedAt = now)
        accountDao.insert(newAccount)
        syncManager.pushAccount(newAccount)
        return newAccount
    }

    suspend fun updateAccount(account: AccountEntity): AccountEntity {
        val updated = account.copy(updatedAt = System.currentTimeMillis())
        accountDao.update(updated)
        syncManager.pushAccount(updated)
        return updated
    }

    suspend fun deleteAccount(accountId: String) {
        val account = accountDao.getById(accountId) ?: return
        val relatedTransfers = transferDao.getTransfersForAccount(accountId)
        val relatedTx = mutableListOf<com.trackit.app.data.local.entity.TransactionEntity>()

        database.withTransaction {
            for (transfer in relatedTransfers) {
                relatedTx.addAll(transferDao.getLegsByTransferId(transfer.id))
                transactionDao.deleteByTransferId(transfer.id)
                transferDao.deleteById(transfer.id)
            }
            transactionDao.deleteByAccountId(accountId)
            accountDao.deleteById(accountId)
        }

        relatedTx.forEach { syncManager.deleteTransaction(it) }
        relatedTransfers.forEach { syncManager.deleteTransfer(it.id) }
        syncManager.deleteAccount(account.id)
    }

    suspend fun createGroup(group: AccountGroupEntity, memberAccountIds: List<String> = emptyList()): AccountGroupEntity {
        val now = System.currentTimeMillis()
        val newGroup = group.copy(createdAt = now, updatedAt = now)
        database.withTransaction {
            accountGroupDao.insert(newGroup)
            if (memberAccountIds.isNotEmpty()) {
                accountDao.assignGroup(newGroup.id, memberAccountIds)
            }
        }
        syncManager.pushAccountGroup(newGroup)
        memberAccountIds.forEach { accId ->
            accountDao.getById(accId)?.let { syncManager.pushAccount(it) }
        }
        return newGroup
    }

    suspend fun updateGroup(group: AccountGroupEntity, memberAccountIds: List<String>): AccountGroupEntity {
        val updated = group.copy(updatedAt = System.currentTimeMillis())
        val previousMembers = accountDao.getAllAccountsSync()
            .filter { it.groupId == group.id }
            .map { it.id }

        database.withTransaction {
            accountGroupDao.update(updated)
            accountDao.clearGroup(group.id)
            if (memberAccountIds.isNotEmpty()) {
                accountDao.assignGroup(group.id, memberAccountIds)
            }
        }
        syncManager.pushAccountGroup(updated)
        (previousMembers + memberAccountIds).distinct().forEach { accId ->
            accountDao.getById(accId)?.let { syncManager.pushAccount(it) }
        }
        return updated
    }

    suspend fun deleteGroup(groupId: String) {
        accountGroupDao.getById(groupId) ?: return
        val now = System.currentTimeMillis()
        val affectedAccounts = accountDao.getAllAccountsSync()
            .filter { it.groupId == groupId }
            .map { it.copy(groupId = null, updatedAt = now) }

        database.withTransaction {
            if (affectedAccounts.isNotEmpty()) {
                accountDao.updateAll(affectedAccounts)
            }
            accountGroupDao.deleteById(groupId)
        }
        syncManager.deleteAccountGroup(groupId)
        affectedAccounts.forEach { syncManager.pushAccount(it) }
    }

    suspend fun reorderAccounts(accounts: List<AccountEntity>) {
        val now = System.currentTimeMillis()
        val updated = accounts.mapIndexed { index, account ->
            account.copy(sortOrder = index, updatedAt = now)
        }
        accountDao.updateAll(updated)
        updated.forEach { syncManager.pushAccount(it) }
    }

    suspend fun reorderGroups(groups: List<AccountGroupEntity>) {
        val now = System.currentTimeMillis()
        val updated = groups.mapIndexed { index, group ->
            group.copy(sortOrder = index, updatedAt = now)
        }
        accountGroupDao.updateAll(updated)
        updated.forEach { syncManager.pushAccountGroup(it) }
    }
}
