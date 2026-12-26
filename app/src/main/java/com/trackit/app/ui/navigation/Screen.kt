package com.trackit.app.ui.navigation

sealed class Screen(val route: String) {
    data object Dashboard : Screen("dashboard")
    data object Transactions : Screen("transactions")
    data object Debts : Screen("debts")
    data object Login : Screen("login")
    data object Welcome : Screen("welcome")
    data object AddTransaction : Screen("add_transaction?startVoice={startVoice}&startTransfer={startTransfer}&fromAccountId={fromAccountId}&toAccountId={toAccountId}&prefillAmount={prefillAmount}") {
        fun createRoute(
            startVoice: Boolean = false,
            startTransfer: Boolean = false,
            fromAccountId: String? = null,
            toAccountId: String? = null,
            prefillAmount: Double? = null
        ): String {
            val base = "add_transaction?startVoice=$startVoice&startTransfer=$startTransfer"
            val fromPart = "&fromAccountId=${fromAccountId ?: ""}"
            val toPart = "&toAccountId=${toAccountId ?: ""}"
            val amtPart = if (prefillAmount != null && prefillAmount > 0) "&prefillAmount=${prefillAmount.toLong()}" else "&prefillAmount=0"
            return "$base$fromPart$toPart$amtPart"
        }
    }
    data object EditTransaction : Screen("edit_transaction/{transactionId}") {
        fun createRoute(transactionId: String): String {
            return "edit_transaction/$transactionId"
        }
    }
    data object Chart : Screen("chart")
    data object Settings : Screen("settings")
    data object CustomKeywords : Screen("custom_keywords")
    data object CategoryBudget : Screen("category_budget")
    data object CategoryDetail : Screen("category_detail/{categoryId}?month={month}&type={type}") {
        fun createRoute(categoryId: String, month: Long, type: String = "EXPENSE"): String {
            return "category_detail/$categoryId?month=$month&type=$type"
        }
    }

    // Search Transactions Screen
    data object SearchTransactions : Screen("search_transactions")

    // Accounts, Groups, Debt & Balance Adjustment
    data object Accounts : Screen("accounts")
    data object AccountForm : Screen("account_form?accountId={accountId}&kind={kind}") {
        fun createRoute(accountId: String? = null, kind: String = "REGULAR"): String {
            val idPart = accountId ?: ""
            return "account_form?accountId=$idPart&kind=$kind"
        }
    }
    data object AccountGroupForm : Screen("account_group_form?groupId={groupId}") {
        fun createRoute(groupId: String? = null): String {
            return "account_group_form?groupId=${groupId ?: ""}"
        }
    }
    data object AdjustBalance : Screen("adjust_balance/{accountId}") {
        fun createRoute(accountId: String): String = "adjust_balance/$accountId"
    }

    // RBAC Screens
    data object AdminDashboard : Screen("admin_dashboard")
    data object PendingVerification : Screen("pending_verification")
}


