package com.trackit.app.data

import com.trackit.app.data.local.entity.AccountEntity
import com.trackit.app.data.local.entity.AccountGroupEntity
import com.trackit.app.data.local.entity.AccountKind
import com.trackit.app.data.local.entity.BudgetSettingEntity
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.local.entity.TransferEntity
import com.trackit.app.util.FirestoreMapper.toAccountEntity
import com.trackit.app.util.FirestoreMapper.toAccountGroupEntity
import com.trackit.app.util.FirestoreMapper.toBudgetSettingEntity
import com.trackit.app.util.FirestoreMapper.toFirestoreJson
import com.trackit.app.util.FirestoreMapper.toTransactionEntity
import com.trackit.app.util.FirestoreMapper.toTransferEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FirestoreMapperAccountsTest {

    @Test
    fun accountGroupEntity_roundTripsFirestoreJson() {
        val original = AccountGroupEntity(
            id = "grp-1",
            name = "Bank",
            sortOrder = 3,
            createdAt = 1000L,
            updatedAt = 2000L
        )
        val restored = JSONObject(original.toFirestoreJson()).toAccountGroupEntity()
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun accountEntity_roundTripsFirestoreJson() {
        val original = AccountEntity(
            id = "acc-1",
            name = "BCA",
            currency = "IDR",
            initialBalance = 1_500_000.0,
            iconName = "account_balance",
            colorHex = "#005BAC",
            groupId = "grp-1",
            sortOrder = 1,
            excludeFromAllAccounts = true,
            kind = AccountKind.REGULAR,
            createdAt = 1000L,
            updatedAt = 2000L
        )
        val restored = JSONObject(original.toFirestoreJson()).toAccountEntity()
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun transferEntity_roundTripsFirestoreJson() {
        val original = TransferEntity(
            id = "tr-1",
            fromAccountId = "acc-1",
            toAccountId = "acc-2",
            date = 5000L,
            note = "Top up GoPay",
            createdAt = 1000L,
            updatedAt = 2000L
        )
        val restored = JSONObject(original.toFirestoreJson()).toTransferEntity()
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun budgetSettingEntity_roundTripsWithDefaultId() {
        val original = BudgetSettingEntity(id = BudgetSettingEntity.DEFAULT_ID, monthlyBudget = 3_000_000.0)
        val restored = JSONObject(original.toFirestoreJson()).toBudgetSettingEntity()
        assertNotNull(restored)
        assertEquals(BudgetSettingEntity.DEFAULT_ID, restored!!.id)
        assertEquals(3_000_000.0, restored.monthlyBudget, 0.001)
    }

    @Test
    fun transactionEntity_roundTripsNewAccountAndAdjustmentFields() {
        val original = TransactionEntity(
            id = "tx-1",
            amount = 50_000.0,
            description = "Penyesuaian saldo",
            categoryId = null,
            date = 3000L,
            createdAt = 4000L,
            type = "INCOME",
            accountId = "acc-1",
            transferId = "tr-1",
            isAdjustment = true
        )
        val restored = JSONObject(original.toFirestoreJson()).toTransactionEntity()
        assertNotNull(restored)
        assertEquals("acc-1", restored!!.accountId)
        assertEquals("tr-1", restored.transferId)
        assertTrue(restored.isAdjustment)
    }

    @Test
    fun dblOrZero_parsesIntegerValueFallback() {
        val json = """
            {
              "name": "projects/p/databases/(default)/documents/users/u/accounts/acc-int",
              "fields": {
                "id": {"stringValue": "acc-int"},
                "name": {"stringValue": "Cash"},
                "currency": {"stringValue": "IDR"},
                "initialBalance": {"integerValue": "250000"},
                "iconName": {"stringValue": "payments"},
                "colorHex": {"stringValue": "#2E7D32"},
                "sortOrder": {"integerValue": "0"},
                "excludeFromAllAccounts": {"booleanValue": false},
                "kind": {"stringValue": "REGULAR"},
                "createdAt": {"integerValue": "1000"},
                "updatedAt": {"integerValue": "2000"}
              }
            }
        """.trimIndent()
        val restored = JSONObject(json).toAccountEntity()
        assertNotNull(restored)
        assertEquals(250_000.0, restored!!.initialBalance, 0.001)
    }
}
