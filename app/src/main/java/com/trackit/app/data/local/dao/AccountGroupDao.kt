package com.trackit.app.data.local.dao

import androidx.room.*
import com.trackit.app.data.local.entity.AccountGroupEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountGroupDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(group: AccountGroupEntity)

    @Update
    suspend fun update(group: AccountGroupEntity)

    @Update
    suspend fun updateAll(groups: List<AccountGroupEntity>)

    @Delete
    suspend fun delete(group: AccountGroupEntity)

    @Query("DELETE FROM account_groups WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM account_groups WHERE id = :id")
    suspend fun getById(id: String): AccountGroupEntity?

    @Query("SELECT * FROM account_groups ORDER BY sortOrder ASC, name ASC")
    fun getAllGroups(): Flow<List<AccountGroupEntity>>

    @Query("SELECT * FROM account_groups ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllGroupsSync(): List<AccountGroupEntity>
}
