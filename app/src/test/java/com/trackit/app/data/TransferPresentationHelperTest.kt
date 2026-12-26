package com.trackit.app.data

import com.trackit.app.data.local.dao.AccountWithBalance
import com.trackit.app.data.local.entity.AccountEntity
import com.trackit.app.data.local.entity.AccountKind
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.repository.DebtTransferDirection
import com.trackit.app.data.repository.TransferPresentationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferPresentationHelperTest {

    @Test
    fun dedupeTransferPairs_mergesDoubleEntryLegsIntoSingleRow() {
        val outLeg = TransactionEntity(
            id = "tx-out",
            amount = 252_500.0,
            description = "BCA → GoPay",
            categoryId = null,
            date = 1_000L,
            type = "EXPENSE",
            accountId = "acc-bca",
            transferId = "tr-1"
        )
        val inLeg = TransactionEntity(
            id = "tx-in",
            amount = 250_000.0,
            description = "BCA → GoPay",
            categoryId = null,
            date = 1_000L,
            type = "INCOME",
            accountId = "acc-gopay",
            transferId = "tr-1"
        )
        val regular = TransactionEntity(
            id = "tx-reg",
            amount = 25_000.0,
            description = "Kopi",
            categoryId = "cat-food",
            date = 2_000L,
            type = "EXPENSE",
            accountId = "acc-gopay"
        )

        val deduped = TransferPresentationHelper.dedupeTransferPairs(listOf(inLeg, outLeg, regular))

        assertEquals(2, deduped.size)
        // Representative row for tr-1 must be the outgoing (EXPENSE) leg
        assertEquals("tx-out", deduped[0].id)
        assertEquals("tx-reg", deduped[1].id)
    }

    @Test
    fun mapTransferPairs_calculatesAdminFeeCorrectly() {
        val outLeg = TransactionEntity(
            id = "tx-out",
            amount = 102_500.0,
            description = "Transfer",
            categoryId = null,
            date = 1_000L,
            type = "EXPENSE",
            accountId = "acc-bca",
            transferId = "tr-fee"
        )
        val inLeg = TransactionEntity(
            id = "tx-in",
            amount = 100_000.0,
            description = "Transfer",
            categoryId = null,
            date = 1_000L,
            type = "INCOME",
            accountId = "acc-ovo",
            transferId = "tr-fee"
        )

        val map = TransferPresentationHelper.mapTransferPairs(listOf(outLeg, inLeg))
        val pair = map["tr-fee"]
        assertNotNull(pair)
        assertEquals(2_500.0, TransferPresentationHelper.calculateTransferFee(pair!!.outgoingLeg!!.amount, pair.incomingLeg!!.amount), 0.001)
    }

    @Test
    fun calculateTotalActiveBalance_excludesHiddenAndDebtAccounts() {
        val accounts = listOf(
            AccountWithBalance(
                AccountEntity(id = "1", name = "Tunai", kind = AccountKind.REGULAR, excludeFromAllAccounts = false),
                totalBalance = 500_000.0
            ),
            AccountWithBalance(
                AccountEntity(id = "2", name = "BCA", kind = AccountKind.REGULAR, excludeFromAllAccounts = false),
                totalBalance = 2_000_000.0
            ),
            AccountWithBalance(
                AccountEntity(id = "3", name = "Dana Darurat", kind = AccountKind.REGULAR, excludeFromAllAccounts = true),
                totalBalance = 10_000_000.0
            ),
            AccountWithBalance(
                AccountEntity(id = "4", name = "Budi", kind = AccountKind.DEBT, excludeFromAllAccounts = true),
                totalBalance = 300_000.0
            ),
            AccountWithBalance(
                AccountEntity(id = "5", name = "Toko", kind = AccountKind.DEBT, excludeFromAllAccounts = false),
                totalBalance = -150_000.0
            )
        )

        val total = TransferPresentationHelper.calculateTotalActiveBalance(accounts)
        assertEquals(2_500_000.0, total, 0.001)
    }

    @Test
    fun calculateAdjustmentDelta_handlesPositiveAndNegativeAdjustments() {
        assertEquals(50_000.0, TransferPresentationHelper.calculateAdjustmentDelta(100_000.0, 150_000.0), 0.001)
        assertEquals(-25_000.0, TransferPresentationHelper.calculateAdjustmentDelta(100_000.0, 75_000.0), 0.001)
        assertEquals(0.0, TransferPresentationHelper.calculateAdjustmentDelta(100_000.0, 100_000.0), 0.001)
    }

    @Test
    fun getDebtTransferDirection_mapsCorrectDirections() {
        assertEquals(
            DebtTransferDirection.THEY_OWE,
            TransferPresentationHelper.getDebtTransferDirection(AccountKind.REGULAR, AccountKind.DEBT)
        )
        assertEquals(
            DebtTransferDirection.I_OWE,
            TransferPresentationHelper.getDebtTransferDirection(AccountKind.DEBT, AccountKind.REGULAR)
        )
        assertEquals(
            DebtTransferDirection.NOT_DEBT,
            TransferPresentationHelper.getDebtTransferDirection(AccountKind.REGULAR, AccountKind.REGULAR)
        )
    }

    @Test
    fun splitDebtAccounts_separatesReceivablePayableAndSettled() {
        val debts = listOf(
            AccountWithBalance(AccountEntity(id = "d1", name = "Andi", kind = AccountKind.DEBT), 200_000.0),
            AccountWithBalance(AccountEntity(id = "d2", name = "Siti", kind = AccountKind.DEBT), -50_000.0),
            AccountWithBalance(AccountEntity(id = "d3", name = "Rina", kind = AccountKind.DEBT), 0.0)
        )
        val (theyOwe, iOwe, settled) = TransferPresentationHelper.splitDebtAccounts(debts)

        assertEquals(1, theyOwe.size)
        assertEquals("Andi", theyOwe[0].account.name)
        assertEquals(1, iOwe.size)
        assertEquals("Siti", iOwe[0].account.name)
        assertEquals(1, settled.size)
        assertTrue(settled[0].account.name == "Rina")
    }
}
