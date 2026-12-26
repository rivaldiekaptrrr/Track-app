package com.trackit.app.data.local.dao

import androidx.room.*
import com.trackit.app.data.local.entity.AccountEntity
import kotlinx.coroutines.flow.Flow

data class AccountWithBalance(
    @Embedded val account: AccountEntity,
    val totalBalance: Double
)

@Dao
interface AccountDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: AccountEntity)

    @Update
    suspend fun update(account: AccountEntity)

    @Update
    suspend fun updateAll(accounts: List<AccountEntity>)

    @Delete
    suspend fun delete(account: AccountEntity)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getById(id: String): AccountEntity?

    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, name ASC")
    fun getAllAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllAccountsSync(): List<AccountEntity>

    @Query("""
        SELECT a.*, 
            a.initialBalance + COALESCE((
                SELECT SUM(CASE WHEN t.type = 'INCOME' THEN t.amount ELSE -t.amount END)
                FROM transactions t
                WHERE t.accountId = a.id
            ), 0.0) AS totalBalance
        FROM accounts a
        WHERE a.kind = :kind
        ORDER BY a.sortOrder ASC, a.name ASC
    """)
    fun getAccountsWithBalanceByKind(kind: String): Flow<List<AccountWithBalance>>

    @Query("""
        SELECT a.*, 
            a.initialBalance + COALESCE((
                SELECT SUM(CASE WHEN t.type = 'INCOME' THEN t.amount ELSE -t.amount END)
                FROM transactions t
                WHERE t.accountId = a.id
            ), 0.0) AS totalBalance
        FROM accounts a
        ORDER BY a.sortOrder ASC, a.name ASC
    """)
    fun getAllAccountsWithBalance(): Flow<List<AccountWithBalance>>

    @Query("""
        SELECT a.*, 
            a.initialBalance + COALESCE((
                SELECT SUM(CASE WHEN t.type = 'INCOME' THEN t.amount ELSE -t.amount END)
                FROM transactions t
                WHERE t.accountId = a.id
            ), 0.0) AS totalBalance
        FROM accounts a
        WHERE a.id = :accountId
        LIMIT 1
    """)
    suspend fun getAccountWithBalanceById(accountId: String): AccountWithBalance?

    @Query("UPDATE accounts SET groupId = NULL WHERE groupId = :groupId")
    suspend fun clearGroup(groupId: String)

    @Query("UPDATE accounts SET groupId = :groupId WHERE id IN (:accountIds)")
    suspend fun assignGroup(groupId: String?, accountIds: List<String>)
}
