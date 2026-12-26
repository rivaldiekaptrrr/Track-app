package com.trackit.app.data.repository

import androidx.room.withTransaction
import com.trackit.app.data.local.TrackItDatabase
import com.trackit.app.data.local.dao.AccountDao
import com.trackit.app.data.local.dao.TransactionDao
import com.trackit.app.data.local.dao.TransferDao
import com.trackit.app.data.local.entity.AccountEntity
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.local.entity.TransferEntity
import com.trackit.app.util.SyncManager
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class TransferBundle(
    val transfer: TransferEntity,
    val outgoingLeg: TransactionEntity,
    val incomingLeg: TransactionEntity
)

@Singleton
class TransferRepository @Inject constructor(
    private val database: TrackItDatabase,
    private val accountDao: AccountDao,
    private val transferDao: TransferDao,
    private val transactionDao: TransactionDao,
    private val syncManager: SyncManager
) {
    private suspend fun requireAccounts(
        fromAccountId: String,
        toAccountId: String
    ): Pair<AccountEntity, AccountEntity> {
        if (fromAccountId == toAccountId) {
            throw IllegalArgumentException("Akun asal dan tujuan tidak boleh sama")
        }
        val from = accountDao.getById(fromAccountId)
            ?: throw IllegalArgumentException("Akun asal tidak ditemukan")
        val to = accountDao.getById(toAccountId)
            ?: throw IllegalArgumentException("Akun tujuan tidak ditemukan")
        return from to to
    }

    suspend fun getTransferBundle(transferId: String): TransferBundle? {
        val transfer = transferDao.getById(transferId) ?: return null
        val legs = transferDao.getLegsByTransferId(transferId)
        val outLeg = legs.firstOrNull { it.type == "EXPENSE" } ?: return null
        val inLeg = legs.firstOrNull { it.type == "INCOME" } ?: return null
        return TransferBundle(transfer, outLeg, inLeg)
    }

    suspend fun createTransfer(
        fromAccountId: String,
        toAccountId: String,
        fromAmount: Double,
        toAmount: Double = fromAmount,
        date: Long,
        note: String = ""
    ): TransferBundle {
        require(fromAmount > 0.0 && toAmount > 0.0) { "Nominal transfer harus lebih besar dari Rp 0" }
        val (fromAccount, toAccount) = requireAccounts(fromAccountId, toAccountId)
        val now = System.currentTimeMillis()
        val transferId = UUID.randomUUID().toString()
        val description = note.trim().ifEmpty { "${fromAccount.name} → ${toAccount.name}" }

        val transfer = TransferEntity(
            id = transferId,
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            date = date,
            note = note.trim(),
            createdAt = now,
            updatedAt = now
        )
        val outgoingLeg = TransactionEntity(
            id = UUID.randomUUID().toString(),
            amount = fromAmount,
            description = description,
            categoryId = null,
            date = date,
            createdAt = now,
            type = "EXPENSE",
            accountId = fromAccountId,
            transferId = transferId,
            isAdjustment = false
        )
        val incomingLeg = TransactionEntity(
            id = UUID.randomUUID().toString(),
            amount = toAmount,
            description = description,
            categoryId = null,
            date = date,
            createdAt = now + 1,
            type = "INCOME",
            accountId = toAccountId,
            transferId = transferId,
            isAdjustment = false
        )

        database.withTransaction {
            transferDao.insert(transfer)
            transactionDao.insert(outgoingLeg)
            transactionDao.insert(incomingLeg)
        }

        syncManager.pushTransfer(transfer)
        syncManager.pushTransaction(outgoingLeg)
        syncManager.pushTransaction(incomingLeg)
        return TransferBundle(transfer, outgoingLeg, incomingLeg)
    }

    suspend fun updateTransfer(
        transferId: String,
        fromAccountId: String,
        toAccountId: String,
        fromAmount: Double,
        toAmount: Double = fromAmount,
        date: Long,
        note: String = ""
    ): TransferBundle {
        require(fromAmount > 0.0 && toAmount > 0.0) { "Nominal transfer harus lebih besar dari Rp 0" }
        val (fromAccount, toAccount) = requireAccounts(fromAccountId, toAccountId)
        val existingBundle = getTransferBundle(transferId)
            ?: throw IllegalStateException("Data transfer tidak ditemukan")
        val now = System.currentTimeMillis()
        val description = note.trim().ifEmpty { "${fromAccount.name} → ${toAccount.name}" }

        val updatedTransfer = existingBundle.transfer.copy(
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            date = date,
            note = note.trim(),
            updatedAt = now
        )
        val updatedOut = existingBundle.outgoingLeg.copy(
            accountId = fromAccountId,
            amount = fromAmount,
            description = description,
            date = date
        )
        val updatedIn = existingBundle.incomingLeg.copy(
            accountId = toAccountId,
            amount = toAmount,
            description = description,
            date = date
        )

        database.withTransaction {
            transferDao.update(updatedTransfer)
            transactionDao.update(updatedOut)
            transactionDao.update(updatedIn)
        }

        syncManager.pushTransfer(updatedTransfer)
        syncManager.pushTransaction(updatedOut)
        syncManager.pushTransaction(updatedIn)
        return TransferBundle(updatedTransfer, updatedOut, updatedIn)
    }

    suspend fun deleteTransfer(transferId: String): TransferBundle? {
        val bundle = getTransferBundle(transferId) ?: return null
        database.withTransaction {
            transactionDao.deleteByTransferId(transferId)
            transferDao.deleteById(transferId)
        }
        syncManager.deleteTransaction(bundle.outgoingLeg)
        syncManager.deleteTransaction(bundle.incomingLeg)
        syncManager.deleteTransfer(transferId)
        return bundle
    }

    suspend fun restoreTransferBundle(bundle: TransferBundle) {
        database.withTransaction {
            transferDao.insert(bundle.transfer)
            transactionDao.insert(bundle.outgoingLeg)
            transactionDao.insert(bundle.incomingLeg)
        }
        syncManager.pushTransfer(bundle.transfer)
        syncManager.pushTransaction(bundle.outgoingLeg)
        syncManager.pushTransaction(bundle.incomingLeg)
    }

    suspend fun replaceTransactionWithTransfer(
        transactionId: String,
        fromAccountId: String,
        toAccountId: String,
        fromAmount: Double,
        toAmount: Double = fromAmount,
        date: Long,
        note: String = ""
    ): TransferBundle {
        require(fromAmount > 0.0 && toAmount > 0.0) { "Nominal transfer harus lebih besar dari Rp 0" }
        val (fromAccount, toAccount) = requireAccounts(fromAccountId, toAccountId)
        val now = System.currentTimeMillis()
        val transferId = UUID.randomUUID().toString()
        val description = note.trim().ifEmpty { "${fromAccount.name} → ${toAccount.name}" }

        val transfer = TransferEntity(
            id = transferId,
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            date = date,
            note = note.trim(),
            createdAt = now,
            updatedAt = now
        )
        val outgoingLeg = TransactionEntity(
            id = UUID.randomUUID().toString(),
            amount = fromAmount,
            description = description,
            categoryId = null,
            date = date,
            createdAt = now,
            type = "EXPENSE",
            accountId = fromAccountId,
            transferId = transferId,
            isAdjustment = false
        )
        val incomingLeg = TransactionEntity(
            id = UUID.randomUUID().toString(),
            amount = toAmount,
            description = description,
            categoryId = null,
            date = date,
            createdAt = now + 1,
            type = "INCOME",
            accountId = toAccountId,
            transferId = transferId,
            isAdjustment = false
        )

        var existingTx: TransactionEntity? = null
        database.withTransaction {
            existingTx = transactionDao.getById(transactionId)
            transferDao.insert(transfer)
            transactionDao.insert(outgoingLeg)
            transactionDao.insert(incomingLeg)
            if (existingTx != null) {
                transactionDao.deleteById(transactionId)
            }
        }

        syncManager.pushTransfer(transfer)
        syncManager.pushTransaction(outgoingLeg)
        syncManager.pushTransaction(incomingLeg)
        existingTx?.let { syncManager.deleteTransaction(it) }
        return TransferBundle(transfer, outgoingLeg, incomingLeg)
    }

    suspend fun replaceTransferWithTransaction(
        transferId: String,
        transaction: TransactionEntity
    ): TransactionEntity {
        val cleanTx = transaction.copy(transferId = null)
        var deletedBundle: TransferBundle? = null
        database.withTransaction {
            deletedBundle = getTransferBundle(transferId)
            transactionDao.deleteByTransferId(transferId)
            transferDao.deleteById(transferId)
            transactionDao.insert(cleanTx)
        }

        deletedBundle?.let { bundle ->
            syncManager.deleteTransaction(bundle.outgoingLeg)
            syncManager.deleteTransaction(bundle.incomingLeg)
        }
        syncManager.deleteTransfer(transferId)
        syncManager.pushTransaction(cleanTx)
        return cleanTx
    }

    suspend fun adjustBalance(
        accountId: String,
        targetBalance: Double,
        date: Long = System.currentTimeMillis(),
        note: String = ""
    ): TransactionEntity? {
        val accWithBalance = accountDao.getAccountWithBalanceById(accountId)
            ?: throw IllegalArgumentException("Akun tidak ditemukan")
        val delta = TransferPresentationHelper.calculateAdjustmentDelta(accWithBalance.totalBalance, targetBalance)
        if (abs(delta) < 0.01) return null

        val type = if (delta > 0.0) "INCOME" else "EXPENSE"
        val description = note.trim().ifEmpty { "Penyesuaian saldo ${accWithBalance.account.name}" }
        val tx = TransactionEntity(
            id = UUID.randomUUID().toString(),
            amount = abs(delta),
            description = description,
            categoryId = null,
            date = date,
            createdAt = System.currentTimeMillis(),
            type = type,
            accountId = accountId,
            transferId = null,
            isAdjustment = true
        )
        transactionDao.insert(tx)
        syncManager.pushTransaction(tx)
        return tx
    }

    suspend fun forgiveDebtAccount(accountId: String): TransactionEntity? {
        val accWithBalance = accountDao.getAccountWithBalanceById(accountId)
            ?: throw IllegalArgumentException("Akun hutang tidak ditemukan")
        if (abs(accWithBalance.totalBalance) < 0.01) return null
        return adjustBalance(
            accountId = accountId,
            targetBalance = 0.0,
            note = "Pelunasan / ikhlaskan ${accWithBalance.account.name}"
        )
    }
}
