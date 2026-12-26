package com.trackit.app.ui.navigation

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.google.firebase.auth.FirebaseAuth
import com.trackit.app.data.local.PreferencesManager
import com.trackit.app.data.local.ThemeMode
import com.trackit.app.data.repository.AccessLevel
import com.trackit.app.data.repository.AuthRepository
import com.trackit.app.ui.accounts.AccountFormScreen
import com.trackit.app.ui.accounts.AccountGroupFormScreen
import com.trackit.app.ui.accounts.AccountsScreen
import com.trackit.app.ui.accounts.AdjustBalanceScreen
import com.trackit.app.ui.accounts.DebtScreen
import com.trackit.app.ui.admin.AdminDashboardScreen
import com.trackit.app.ui.auth.AuthViewModel
import com.trackit.app.ui.auth.LoginScreen
import com.trackit.app.ui.auth.PendingVerificationScreen
import com.trackit.app.ui.auth.WelcomeScreen
import com.trackit.app.ui.budget.CategoryBudgetScreen
import com.trackit.app.ui.chart.ChartScreen
import com.trackit.app.ui.chart.category_detail.CategoryDetailScreen
import com.trackit.app.ui.dashboard.DashboardScreen
import com.trackit.app.ui.nfc.NfcScanBottomSheet
import com.trackit.app.ui.nfc.NfcUiState
import com.trackit.app.ui.nfc.NfcViewModel
import com.trackit.app.ui.search.SearchTransactionScreen
import com.trackit.app.ui.settings.CustomKeywordScreen
import com.trackit.app.ui.settings.ExportReportDialog
import com.trackit.app.ui.settings.SettingsScreen
import com.trackit.app.ui.settings.SettingsViewModel
import com.trackit.app.ui.transaction.AddEditTransactionScreen
import com.trackit.app.ui.transaction.TransactionsScreen
import com.trackit.app.util.BackupManager
import kotlinx.coroutines.launch

@Composable
fun TrackItNavHost(
    navController: NavHostController,
    startDestination: String = Screen.Dashboard.route,
    authRepository: AuthRepository,
    preferencesManager: PreferencesManager,
    onExportPdf: (title: String, startDate: Long, endDate: Long, typeFilter: String) -> Unit,
    onExportCsv: (title: String, startDate: Long, endDate: Long, typeFilter: String) -> Unit
) {
    val authViewModel: AuthViewModel = hiltViewModel()
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val nfcViewModel: NfcViewModel = hiltViewModel()

    val settingsUiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val nfcUiState by nfcViewModel.uiState.collectAsStateWithLifecycle()
    val nfcCategories by nfcViewModel.categories.collectAsStateWithLifecycle()
    val recordSuccessMessage by nfcViewModel.recordSuccessMessage.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val currentBase = currentRoute?.substringBefore("?")?.substringBefore("/")

    val bottomBarRoutes = setOf(
        Screen.Dashboard.route,
        Screen.Transactions.route,
        Screen.Chart.route,
        Screen.Settings.route
    )
    val drawerEnabledRoutes = bottomBarRoutes + setOf(
        Screen.Accounts.route,
        Screen.Debts.route
    )

    val shouldShowNavBar = currentBase != null && currentBase in bottomBarRoutes
    val shouldShowDrawer = currentBase != null && currentBase in drawerEnabledRoutes

    var showExportDialog by remember { mutableStateOf(false) }
    var showNfcSheet by remember { mutableStateOf(false) }

    // Auto-open NFC bottom sheet when an e-Money card is tapped in background
    LaunchedEffect(nfcUiState) {
        if (nfcUiState is NfcUiState.Success || nfcUiState is NfcUiState.Error) {
            showNfcSheet = true
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            BackupManager.isRestoring = true
            BackupManager.restoreDatabase(context, it)
            Toast.makeText(
                context,
                "Silakan tutup aplikasi secara manual dari Recent Apps dan buka kembali.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val currentUser = FirebaseAuth.getInstance().currentUser
    val isOnline = settingsUiState.isOnlineMode && currentUser != null
    val displayName = currentUser?.displayName?.takeIf { it.isNotBlank() }
        ?: if (isOnline) "Pengguna TrackIt" else "Mode Offline"
    val email = if (isOnline) (settingsUiState.currentUserEmail ?: currentUser?.email) else null
    val photoUrl = if (isOnline) currentUser?.photoUrl?.toString() else null

    val isSystemDark = isSystemInDarkTheme()
    val isDarkTheme = when (settingsUiState.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemDark
    }

    val openDrawer: () -> Unit = {
        coroutineScope.launch { drawerState.open() }
    }

    val navigateFromDrawer: (String) -> Unit = { route ->
        coroutineScope.launch { drawerState.close() }
        if (currentBase != route.substringBefore("?").substringBefore("/")) {
            if (route in bottomBarRoutes) {
                navController.navigate(route) {
                    popUpTo(Screen.Dashboard.route) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            } else {
                navController.navigate(route) {
                    launchSingleTop = true
                }
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = shouldShowDrawer,
        drawerContent = {
            if (shouldShowDrawer) {
                TrackItDrawerContent(
                    currentRoute = currentRoute,
                    displayName = displayName,
                    email = email,
                    photoUrl = photoUrl,
                    isOnline = isOnline,
                    isDarkTheme = isDarkTheme,
                    isNfcSupported = nfcViewModel.isNfcSupported(context),
                    onNavigate = navigateFromDrawer,
                    onOpenNfc = {
                        coroutineScope.launch { drawerState.close() }
                        showNfcSheet = true
                        nfcViewModel.checkAndStartScanning(context)
                    },
                    onOpenExport = {
                        coroutineScope.launch { drawerState.close() }
                        showExportDialog = true
                    },
                    onOpenRestore = {
                        coroutineScope.launch { drawerState.close() }
                        restoreLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                    },
                    onToggleDarkMode = {
                        settingsViewModel.setThemeMode(if (isDarkTheme) ThemeMode.LIGHT else ThemeMode.DARK)
                    },
                    onAuthAction = {
                        coroutineScope.launch { drawerState.close() }
                        if (isOnline) {
                            settingsViewModel.signOut()
                        }
                        navController.navigate(Screen.Login.route) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                )
            }
        }
    ) {
        Scaffold(
            bottomBar = {
                if (shouldShowNavBar) {
                    TrackItBottomNavBar(
                        navController = navController,
                        onAddClick = {
                            navController.navigate(Screen.AddTransaction.createRoute(startVoice = false))
                        },
                        onMicLongClick = {
                            navController.navigate(Screen.AddTransaction.createRoute(startVoice = true))
                        }
                    )
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(Screen.Dashboard.route) {
                    DashboardScreen(
                        onOpenDrawer = openDrawer,
                        onAddTransaction = {
                            navController.navigate(Screen.AddTransaction.createRoute())
                        },
                        onEditTransaction = { id ->
                            navController.navigate(Screen.EditTransaction.createRoute(id))
                        },
                        onNavigateToSettings = {
                            navController.navigate(Screen.Settings.route) {
                                popUpTo(Screen.Dashboard.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onNavigateToTransactions = {
                            navController.navigate(Screen.Transactions.route) {
                                popUpTo(Screen.Dashboard.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onAddTransactionWithVoice = {
                            navController.navigate(Screen.AddTransaction.createRoute(startVoice = true))
                        }
                    )
                }

                composable(Screen.Transactions.route) {
                    TransactionsScreen(
                        onOpenDrawer = openDrawer,
                        onEditTransaction = { id ->
                            navController.navigate(Screen.EditTransaction.createRoute(id))
                        },
                        onNavigateToSearch = {
                            navController.navigate(Screen.SearchTransactions.route)
                        },
                        onAddTransactionWithVoice = {
                            navController.navigate(Screen.AddTransaction.createRoute(startVoice = true))
                        }
                    )
                }

                composable(
                    route = Screen.AddTransaction.route,
                    arguments = listOf(
                        navArgument("startVoice") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument("startTransfer") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument("fromAccountId") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("toAccountId") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("prefillAmount") {
                            type = NavType.LongType
                            defaultValue = 0L
                        }
                    )
                ) { backStackEntry ->
                    val startVoice = backStackEntry.arguments?.getBoolean("startVoice") ?: false
                    AddEditTransactionScreen(
                        startVoice = startVoice,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.EditTransaction.route,
                    arguments = listOf(
                        navArgument("transactionId") { type = NavType.StringType }
                    )
                ) {
                    AddEditTransactionScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(Screen.Chart.route) {
                    ChartScreen(
                        onOpenDrawer = openDrawer,
                        onNavigateToCategoryDetail = { categoryId, month, type ->
                            navController.navigate(Screen.CategoryDetail.createRoute(categoryId, month, type))
                        },
                        onNavigateToSearch = {
                            navController.navigate(Screen.SearchTransactions.route)
                        }
                    )
                }

                composable(Screen.SearchTransactions.route) {
                    SearchTransactionScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onEditTransaction = { transactionId ->
                            navController.navigate(Screen.EditTransaction.createRoute(transactionId))
                        }
                    )
                }

                composable(Screen.Settings.route) {
                    SettingsScreen(
                        onOpenDrawer = openDrawer,
                        onNavigateToLogin = {
                            navController.navigate(Screen.Login.route)
                        }
                    )
                }

                composable(Screen.CustomKeywords.route) {
                    CustomKeywordScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(Screen.CategoryBudget.route) {
                    CategoryBudgetScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.CategoryDetail.route,
                    arguments = listOf(
                        navArgument("categoryId") { type = NavType.StringType },
                        navArgument("month") {
                            type = NavType.LongType
                            defaultValue = 0L
                        },
                        navArgument("type") {
                            type = NavType.StringType
                            defaultValue = "EXPENSE"
                        }
                    )
                ) {
                    CategoryDetailScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onEditTransaction = { transactionId ->
                            navController.navigate(Screen.EditTransaction.createRoute(transactionId))
                        }
                    )
                }

                composable(Screen.Accounts.route) {
                    AccountsScreen(
                        onOpenDrawer = openDrawer,
                        onAddAccount = { kind ->
                            navController.navigate(Screen.AccountForm.createRoute(kind = kind))
                        },
                        onEditAccount = { accountId, kind ->
                            navController.navigate(Screen.AccountForm.createRoute(accountId = accountId, kind = kind))
                        },
                        onAddGroup = {
                            navController.navigate(Screen.AccountGroupForm.createRoute())
                        },
                        onEditGroup = { groupId ->
                            navController.navigate(Screen.AccountGroupForm.createRoute(groupId = groupId))
                        },
                        onAdjustBalance = { accountId ->
                            navController.navigate(Screen.AdjustBalance.createRoute(accountId))
                        },
                        onStartTransfer = {
                            navController.navigate(Screen.AddTransaction.createRoute(startTransfer = true))
                        }
                    )
                }

                composable(Screen.Debts.route) {
                    DebtScreen(
                        onOpenDrawer = openDrawer,
                        onAddDebtContact = {
                            navController.navigate(Screen.AccountForm.createRoute(kind = "DEBT"))
                        },
                        onEditDebtContact = { accountId ->
                            navController.navigate(Screen.AccountForm.createRoute(accountId = accountId, kind = "DEBT"))
                        },
                        onSettleDebt = { debtAccountId, suggestedAmount, theyOwe ->
                            navController.navigate(
                                Screen.AddTransaction.createRoute(
                                    startTransfer = true,
                                    fromAccountId = if (theyOwe) debtAccountId else null,
                                    toAccountId = if (theyOwe) null else debtAccountId,
                                    prefillAmount = suggestedAmount
                                )
                            )
                        }
                    )
                }

                composable(
                    route = Screen.AccountForm.route,
                    arguments = listOf(
                        navArgument("accountId") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("kind") {
                            type = NavType.StringType
                            defaultValue = "REGULAR"
                        }
                    )
                ) { backStackEntry ->
                    val accountId = backStackEntry.arguments?.getString("accountId")?.takeIf { it.isNotBlank() }
                    val kind = backStackEntry.arguments?.getString("kind") ?: "REGULAR"
                    AccountFormScreen(
                        accountId = accountId,
                        initialKind = kind,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.AccountGroupForm.route,
                    arguments = listOf(
                        navArgument("groupId") {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { backStackEntry ->
                    val groupId = backStackEntry.arguments?.getString("groupId")?.takeIf { it.isNotBlank() }
                    AccountGroupFormScreen(
                        groupId = groupId,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.AdjustBalance.route,
                    arguments = listOf(
                        navArgument("accountId") { type = NavType.StringType }
                    )
                ) { backStackEntry ->
                    val accountId = backStackEntry.arguments?.getString("accountId") ?: ""
                    AdjustBalanceScreen(
                        accountId = accountId,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(Screen.Login.route) {
                    LoginScreen(
                        onLoginSuccess = { level ->
                            val dest = when (level) {
                                AccessLevel.ADMIN -> Screen.AdminDashboard.route
                                AccessLevel.NONE -> Screen.PendingVerification.route
                                else -> Screen.Dashboard.route
                            }
                            navController.navigate(dest) {
                                popUpTo(Screen.Login.route) { inclusive = true }
                            }
                        },
                        onSkip = {
                            navController.navigate(Screen.Dashboard.route) {
                                popUpTo(Screen.Login.route) { inclusive = true }
                            }
                        }
                    )
                }

                composable(Screen.Welcome.route) {
                    val vm: AuthViewModel = hiltViewModel()
                    WelcomeScreen(
                        onContinue = {
                            vm.setSeenWelcome()
                            navController.navigate(Screen.Login.route) {
                                popUpTo(Screen.Welcome.route) { inclusive = true }
                            }
                        }
                    )
                }

                composable(Screen.PendingVerification.route) {
                    PendingVerificationScreen(
                        authRepository = authRepository,
                        preferencesManager = preferencesManager,
                        onAccessGranted = { level ->
                            val dest = when (level) {
                                AccessLevel.ADMIN -> Screen.AdminDashboard.route
                                AccessLevel.NONE -> Screen.PendingVerification.route
                                else -> Screen.Dashboard.route
                            }
                            navController.navigate(dest) {
                                popUpTo(Screen.PendingVerification.route) { inclusive = true }
                            }
                        },
                        onLogout = {
                            authViewModel.signOut()
                            navController.navigate(Screen.Login.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }

                composable(Screen.AdminDashboard.route) {
                    AdminDashboardScreen(
                        onLogout = {
                            authViewModel.signOut()
                            navController.navigate(Screen.Login.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }
        }
    }

    if (showExportDialog) {
        ExportReportDialog(
            onDismiss = { showExportDialog = false },
            isExpenseOnlyMode = settingsUiState.isExpenseOnlyMode,
            onExportPdf = { title, startDate, endDate, typeFilter ->
                showExportDialog = false
                onExportPdf(title, startDate, endDate, typeFilter)
            },
            onExportCsv = { title, startDate, endDate, typeFilter ->
                showExportDialog = false
                onExportCsv(title, startDate, endDate, typeFilter)
            }
        )
    }

    if (showNfcSheet) {
        NfcScanBottomSheet(
            uiState = nfcUiState,
            categories = nfcCategories,
            recordSuccessMessage = recordSuccessMessage,
            onClearRecordSuccessMessage = { nfcViewModel.clearRecordSuccessMessage() },
            onDismiss = {
                showNfcSheet = false
                nfcViewModel.resetState()
            },
            onRetry = {
                nfcViewModel.retryScanning(context)
            },
            onRecordExpense = { _, _ ->
                showNfcSheet = false
                nfcViewModel.resetState()
                navController.navigate(Screen.AddTransaction.createRoute())
            },
            onRecordLastTransaction = { category, keyword, customLoc ->
                nfcViewModel.recordLastTransaction(category, keyword, customLoc)
            }
        )
    }
}
