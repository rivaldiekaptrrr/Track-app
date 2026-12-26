package com.trackit.app.util

import android.util.Log
import com.trackit.app.data.local.entity.AccountEntity
import com.trackit.app.data.local.entity.AccountGroupEntity
import com.trackit.app.data.local.entity.AccountKind
import com.trackit.app.data.local.entity.BudgetSettingEntity
import com.trackit.app.data.local.entity.CategoryBudgetEntity
import com.trackit.app.data.local.entity.CategoryEntity
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.local.entity.TransferEntity
import org.json.JSONObject

/**
 * Converts Kotlin data entities to Firestore REST API JSON format and vice versa.
 */
object FirestoreMapper {

    private fun JSONObject.putStr(key: String, value: String?) {
        val v = JSONObject()
        if (value == null) v.put("nullValue", JSONObject.NULL) else v.put("stringValue", value)
        put(key, v)
    }
    private fun JSONObject.putLng(key: String, value: Long?) {
        val v = JSONObject()
        if (value == null) v.put("nullValue", JSONObject.NULL) else v.put("integerValue", value.toString())
        put(key, v)
    }
    private fun JSONObject.putInt(key: String, value: Int) {
        put(key, JSONObject().put("integerValue", value.toString()))
    }
    private fun JSONObject.putDbl(key: String, value: Double) {
        put(key, JSONObject().put("doubleValue", value))
    }
    private fun JSONObject.putBool(key: String, value: Boolean) {
        put(key, JSONObject().put("booleanValue", value))
    }
    private fun JSONObject.strOrNull(key: String): String? {
        if (!has(key)) return null
        val f = getJSONObject(key)
        return if (f.has("stringValue")) f.getString("stringValue") else null
    }
    private fun JSONObject.longOrNull(key: String): Long? {
        if (!has(key)) return null
        val f = getJSONObject(key)
        return if (f.has("integerValue")) f.getString("integerValue").toLongOrNull() else null
    }
    private fun JSONObject.intOrZero(key: String): Int {
        if (!has(key)) return 0
        val f = getJSONObject(key)
        return if (f.has("integerValue")) f.getString("integerValue").toIntOrNull() ?: 0 else 0
    }
    private const val TAG = "FirestoreMapper"

    private fun JSONObject.dblOrZero(key: String): Double {
        if (!has(key)) return 0.0
        val f = getJSONObject(key)
        return when {
            f.has("doubleValue") -> f.getDouble("doubleValue")
            f.has("integerValue") -> f.getString("integerValue").toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
    }
    private fun JSONObject.boolOrFalse(key: String): Boolean {
        if (!has(key)) return false
        val f = getJSONObject(key)
        return if (f.has("booleanValue")) f.getBoolean("booleanValue") else false
    }
    private fun fields(block: JSONObject.() -> Unit): String =
        JSONObject().put("fields", JSONObject().apply(block)).toString()

    // ======================= TRANSACTION =======================

    fun TransactionEntity.toFirestoreJson(): String = fields {
        putStr("id", id)
        putDbl("amount", amount)
        putStr("description", description)
        putStr("categoryId", categoryId)
        putLng("date", date)
        putLng("createdAt", createdAt)
        putBool("isRecurring", isRecurring)
        putStr("recurringType", recurringType)
        putInt("recurringDayOfMonth", recurringDayOfMonth ?: 0)
        putStr("parentRecurringId", parentRecurringId)
        putLng("lastGeneratedDate", lastGeneratedDate)
        putStr("type", type)
        putStr("accountId", accountId)
        putStr("transferId", transferId)
        putBool("isAdjustment", isAdjustment)
    }

    fun JSONObject.toTransactionEntity(): TransactionEntity? {
        return try {
            val f = getJSONObject("fields")
            TransactionEntity(
                id = f.strOrNull("id") ?: java.util.UUID.randomUUID().toString(),
                amount = f.dblOrZero("amount"),
                description = f.strOrNull("description") ?: "",
                categoryId = f.strOrNull("categoryId"),
                date = f.longOrNull("date") ?: DateUtils.todayMillis(),
                createdAt = f.longOrNull("createdAt") ?: System.currentTimeMillis(),
                isRecurring = f.boolOrFalse("isRecurring"),
                recurringType = f.strOrNull("recurringType"),
                recurringDayOfMonth = f.intOrZero("recurringDayOfMonth").takeIf { it != 0 },
                parentRecurringId = f.strOrNull("parentRecurringId"),
                lastGeneratedDate = f.longOrNull("lastGeneratedDate"),
                type = f.strOrNull("type") ?: "EXPENSE",
                accountId = f.strOrNull("accountId"),
                transferId = f.strOrNull("transferId"),
                isAdjustment = f.boolOrFalse("isAdjustment")
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse Firestore document: ${e.message}")
            null
        }
    }

    // ======================= CATEGORY =======================

    fun CategoryEntity.toFirestoreJson(): String = fields {
        putStr("id", id)
        putStr("name", name)
        putStr("iconName", iconName)
        putStr("colorHex", colorHex)
        putStr("customKeywords", customKeywords)
        putStr("type", type)
        putBool("isHidden", isHidden)
    }

    fun JSONObject.toCategoryEntity(): CategoryEntity? {
        return try {
            val f = getJSONObject("fields")
            CategoryEntity(
                id = f.strOrNull("id") ?: java.util.UUID.randomUUID().toString(),
                name = f.strOrNull("name") ?: return null,
                iconName = f.strOrNull("iconName") ?: "category",
                colorHex = f.strOrNull("colorHex") ?: "#1565C0",
                customKeywords = f.strOrNull("customKeywords") ?: "",
                type = f.strOrNull("type") ?: "EXPENSE",
                isHidden = f.boolOrFalse("isHidden")
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse Firestore document: ${e.message}")
            null
        }
    }

    // ======================= BUDGET SETTING =======================

    fun BudgetSettingEntity.toFirestoreJson(): String = fields {
        putStr("id", id)
        putDbl("monthlyBudget", monthlyBudget)
    }

    fun JSONObject.toBudgetSettingEntity(): BudgetSettingEntity? {
        return try {
            val f = getJSONObject("fields")
            BudgetSettingEntity(
                id = BudgetSettingEntity.DEFAULT_ID,
                monthlyBudget = f.dblOrZero("monthlyBudget")
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse Firestore document: ${e.message}")
            null
        }
    }

    // ======================= CATEGORY BUDGET =======================

    fun CategoryBudgetEntity.toFirestoreJson(): String = fields {
        putStr("categoryId", categoryId)
        putDbl("amount", amount)
        putDbl("alertPercentage", alertPercentage.toDouble())
        putStr("lastWarningMonth", lastWarningMonth)
    }

    fun JSONObject.toCategoryBudgetEntity(): CategoryBudgetEntity? {
        return try {
            val f = getJSONObject("fields")
            CategoryBudgetEntity(
                categoryId = f.strOrNull("categoryId") ?: return null,
                amount = f.dblOrZero("amount"),
                alertPercentage = f.dblOrZero("alertPercentage").toFloat().coerceIn(0f, 1f),
                lastWarningMonth = f.strOrNull("lastWarningMonth") ?: ""
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse Firestore document: ${e.message}")
            null
        }
    }

    // ======================= ACCOUNT GROUP =======================

    fun AccountGroupEntity.toFirestoreJson(): String = fields {
        putStr("id", id)
        putStr("name", name)
        putInt("sortOrder", sortOrder)
        putLng("createdAt", createdAt)
        putLng("updatedAt", updatedAt)
    }

    fun JSONObject.toAccountGroupEntity(): AccountGroupEntity? {
        return try {
            val f = getJSONObject("fields")
            AccountGroupEntity(
                id = f.strOrNull("id") ?: return null,
                name = f.strOrNull("name") ?: return null,
                sortOrder = f.intOrZero("sortOrder"),
                createdAt = f.longOrNull("createdAt") ?: System.currentTimeMillis(),
                updatedAt = f.longOrNull("updatedAt") ?: System.currentTimeMillis()
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse Firestore document: ${e.message}")
            null
        }
    }

    // ======================= ACCOUNT =======================

    fun AccountEntity.toFirestoreJson(): String = fields {
        putStr("id", id)
        putStr("name", name)
        putStr("currency", currency)
        putDbl("initialBalance", initialBalance)
        putStr("iconName", iconName)
        putStr("colorHex", colorHex)
        putStr("groupId", groupId)
        putInt("sortOrder", sortOrder)
        putBool("excludeFromAllAccounts", excludeFromAllAccounts)
        putStr("kind", kind)
        putLng("createdAt", createdAt)
        putLng("updatedAt", updatedAt)
    }

    fun JSONObject.toAccountEntity(): AccountEntity? {
        return try {
            val f = getJSONObject("fields")
            AccountEntity(
                id = f.strOrNull("id") ?: return null,
                name = f.strOrNull("name") ?: return null,
                currency = f.strOrNull("currency") ?: "IDR",
                initialBalance = f.dblOrZero("initialBalance"),
                iconName = f.strOrNull("iconName") ?: "account_balance_wallet",
                colorHex = f.strOrNull("colorHex") ?: "#1565C0",
                groupId = f.strOrNull("groupId"),
                sortOrder = f.intOrZero("sortOrder"),
                excludeFromAllAccounts = f.boolOrFalse("excludeFromAllAccounts"),
                kind = f.strOrNull("kind") ?: AccountKind.REGULAR,
                createdAt = f.longOrNull("createdAt") ?: System.currentTimeMillis(),
                updatedAt = f.longOrNull("updatedAt") ?: System.currentTimeMillis()
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse Firestore document: ${e.message}")
            null
        }
    }

    // ======================= TRANSFER =======================

    fun TransferEntity.toFirestoreJson(): String = fields {
        putStr("id", id)
        putStr("fromAccountId", fromAccountId)
        putStr("toAccountId", toAccountId)
        putLng("date", date)
        putStr("note", note)
        putLng("createdAt", createdAt)
        putLng("updatedAt", updatedAt)
    }

    fun JSONObject.toTransferEntity(): TransferEntity? {
        return try {
            val f = getJSONObject("fields")
            TransferEntity(
                id = f.strOrNull("id") ?: return null,
                fromAccountId = f.strOrNull("fromAccountId") ?: return null,
                toAccountId = f.strOrNull("toAccountId") ?: return null,
                date = f.longOrNull("date") ?: DateUtils.todayMillis(),
                note = f.strOrNull("note") ?: "",
                createdAt = f.longOrNull("createdAt") ?: System.currentTimeMillis(),
                updatedAt = f.longOrNull("updatedAt") ?: System.currentTimeMillis()
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse Firestore document: ${e.message}")
            null
        }
    }
}
