package com.trackit.app.data.local.dao

import androidx.room.*
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.local.entity.TransferEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransferDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transfer: TransferEntity)

    @Update
    suspend fun update(transfer: TransferEntity)

    @Delete
    suspend fun delete(transfer: TransferEntity)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM transfers WHERE id = :id")
    suspend fun getById(id: String): TransferEntity?

    @Query("SELECT * FROM transfers ORDER BY date DESC, createdAt DESC")
    fun getAllTransfers(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers ORDER BY date DESC, createdAt DESC")
    suspend fun getAllTransfersSync(): List<TransferEntity>

    @Query("SELECT * FROM transfers WHERE fromAccountId = :accountId OR toAccountId = :accountId")
    suspend fun getTransfersForAccount(accountId: String): List<TransferEntity>

    @Query("SELECT * FROM transactions WHERE transferId = :transferId ORDER BY type DESC, createdAt ASC")
    suspend fun getLegsByTransferId(transferId: String): List<TransactionEntity>
}
