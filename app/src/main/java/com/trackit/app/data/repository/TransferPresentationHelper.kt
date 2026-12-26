package com.trackit.app.data.repository

import com.trackit.app.data.local.dao.AccountWithBalance
import com.trackit.app.data.local.entity.AccountKind
import com.trackit.app.data.local.entity.TransactionEntity
import kotlin.math.abs

enum class DebtTransferDirection {
    /** Regular account -> Debt account: someone owes us (piutang bertambah). */
    THEY_OWE,
    /** Debt account -> Regular account: we owe someone (hutang bertambah). */
    I_OWE,
    NOT_DEBT
}

data class TransferPairSummary(
    val transferId: String,
    val outgoingLeg: TransactionEntity?,
    val incomingLeg: TransactionEntity?,
    val representative: TransactionEntity
)

object TransferPresentationHelper {

    /**
     * Deduplicates double-entry transfer legs in an "All Accounts" feed so each
     * transfer appears once instead of twice.
     */
    fun dedupeTransferPairs(transactions: List<TransactionEntity>): List<TransactionEntity> {
        val seenTransferIds = mutableSetOf<String>()
        val result = mutableListOf<TransactionEntity>()
        val legsByTransfer = transactions
            .filter { !it.transferId.isNullOrBlank() }
            .groupBy { it.transferId!! }

        for (tx in transactions) {
            val tId = tx.transferId
            if (tId.isNullOrBlank()) {
                result.add(tx)
            } else if (seenTransferIds.add(tId)) {
                val legs = legsByTransfer[tId].orEmpty()
                // Prefer the outgoing (EXPENSE) leg as the representative row so
                // ordering and primary amount remain deterministic.
                val representative = legs.firstOrNull { it.type == "EXPENSE" } ?: tx
                result.add(representative)
            }
        }
        return result
    }

    /**
     * Maps transferId -> (outgoingLeg, incomingLeg) for rendering "BCA → GoPay"
     * and optional admin fee difference in feeds.
     */
    fun mapTransferPairs(transactions: List<TransactionEntity>): Map<String, TransferPairSummary> {
        return transactions
            .filter { !it.transferId.isNullOrBlank() }
            .groupBy { it.transferId!! }
            .mapValues { (transferId, legs) ->
                val outLeg = legs.firstOrNull { it.type == "EXPENSE" }
                val inLeg = legs.firstOrNull { it.type == "INCOME" }
                TransferPairSummary(
                    transferId = transferId,
                    outgoingLeg = outLeg,
                    incomingLeg = inLeg,
                    representative = outLeg ?: inLeg ?: legs.first()
                )
            }
    }

    /**
     * Total active balance across REGULAR accounts not marked excludeFromAllAccounts.
     * Debt accounts are never included in the active balance.
     */
    fun calculateTotalActiveBalance(accounts: List<AccountWithBalance>): Double {
        return accounts
            .filter { it.account.kind == AccountKind.REGULAR && !it.account.excludeFromAllAccounts }
            .sumOf { it.totalBalance }
    }

    /**
     * Calculates the balance delta needed to bring [currentBalance] to [targetBalance].
     * Positive delta -> INCOME adjustment; Negative delta -> EXPENSE adjustment.
     */
    fun calculateAdjustmentDelta(currentBalance: Double, targetBalance: Double): Double {
        return targetBalance - currentBalance
    }

    /**
     * Determines debt transfer direction from the kinds of source and destination accounts.
     */
    fun getDebtTransferDirection(fromKind: String, toKind: String): DebtTransferDirection {
        return when {
            fromKind == AccountKind.REGULAR && toKind == AccountKind.DEBT -> DebtTransferDirection.THEY_OWE
            fromKind == AccountKind.DEBT && toKind == AccountKind.REGULAR -> DebtTransferDirection.I_OWE
            else -> DebtTransferDirection.NOT_DEBT
        }
    }

    /**
     * Calculates the admin fee when transferring between two same-currency accounts
     * (outgoing > incoming). Returns 0.0 when there is no fee.
     */
    fun calculateTransferFee(fromAmount: Double, toAmount: Double): Double {
        val diff = fromAmount - toAmount
        return if (diff > 0.0) abs(diff) else 0.0
    }

    /**
     * Splits debt accounts into receivables (they owe us, balance > 0) and payables
     * (we owe them, balance < 0). Settled (0.0) accounts are kept in the settled list.
     */
    fun splitDebtAccounts(debtAccounts: List<AccountWithBalance>): Triple<List<AccountWithBalance>, List<AccountWithBalance>, List<AccountWithBalance>> {
        val theyOwe = debtAccounts.filter { it.totalBalance > 0.0 }
        val iOwe = debtAccounts.filter { it.totalBalance < 0.0 }
        val settled = debtAccounts.filter { it.totalBalance == 0.0 }
        return Triple(theyOwe, iOwe, settled)
    }
}
