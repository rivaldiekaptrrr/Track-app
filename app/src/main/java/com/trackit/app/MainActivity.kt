package com.trackit.app

import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import androidx.work.*
import com.trackit.app.data.local.TrackItDatabase
import com.trackit.app.data.local.entity.BudgetSettingEntity
import com.trackit.app.data.repository.CategoryRepository
import com.trackit.app.data.repository.TransactionRepository
import com.trackit.app.ui.biometric.BiometricLockScreen
import com.trackit.app.ui.navigation.Screen
import com.trackit.app.ui.navigation.TrackItNavHost
import com.trackit.app.ui.theme.TrackItTheme
import com.trackit.app.util.BackupManager
import com.trackit.app.util.CurrencyUtils
import com.trackit.app.util.DateUtils
import com.trackit.app.util.PdfExporter
import com.trackit.app.util.CsvExporter
import com.trackit.app.worker.BudgetCheckWorker
import com.trackit.app.worker.RecurringTransactionWorker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import com.trackit.app.data.repository.AuthRepository
import com.trackit.app.data.repository.AccessLevel

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    companion object {
        // Toggle untuk Developer: Set 'false' agar bisa mengambil screenshot dokumentasi.
        // Wajib di-set ke 'true' kembali saat rilis ke Production (FR 3.2 Privacy).
        const val ENABLE_ANTI_SCREENSHOT = false
    }

    @Inject lateinit var transactionRepository: TransactionRepository
    @Inject lateinit var categoryRepository: CategoryRepository
    @Inject lateinit var accountRepository: com.trackit.app.data.repository.AccountRepository
    @Inject lateinit var database: com.trackit.app.data.local.TrackItDatabase
    @Inject lateinit var preferencesManager: com.trackit.app.data.local.PreferencesManager
    @Inject lateinit var syncManager: com.trackit.app.util.SyncManager
    @Inject lateinit var authRepository: AuthRepository
    @Inject lateinit var nfcReaderManager: com.trackit.app.nfc.manager.NfcReaderManager

    private var isAuthenticated by mutableStateOf(false)
    private var isBiometricAvailable by mutableStateOf(false)
    private var isGoingToSystemSettings = false
    private var isSafeToAutoBackup = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        
        var isSplashAnimComplete by mutableStateOf(false)
        lifecycleScope.launch {
            kotlinx.coroutines.delay(1000L) // Jeda 1 detik agar animasi loop dan tiang selesai secara penuh
            isSplashAnimComplete = true
        }
        splashScreen.setKeepOnScreenCondition { !isSplashAnimComplete }
        
        splashScreen.setOnExitAnimationListener { splashScreenViewProvider ->
            val fadeOut = android.animation.ObjectAnimator.ofFloat(
                splashScreenViewProvider.view,
                android.view.View.ALPHA,
                1f,
                0f
            ).apply {
                interpolator = android.view.animation.AccelerateDecelerateInterpolator()
                duration = 250L
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        splashScreenViewProvider.remove()
                    }
                })
            }
            fadeOut.start()
        }
        super.onCreate(savedInstanceState)

        // FR 3.2 - Privacy Screen: Hide content in Recent Apps
        if (ENABLE_ANTI_SCREENSHOT) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }

        // Seed default categories on first launch
        seedCategories()

        // Schedule periodic workers
        scheduleWorkers()

        // For already-logged-in users: start sync eagerly so DashboardViewModel's
        // initial isSyncing=true is read before any composable renders.
        // startSync() is idempotent and safely no-ops if not in online mode.
        if (com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null) {
            lifecycleScope.launch {
                val level = preferencesManager.accessLevel.first()
                if (level != AccessLevel.NONE && level != AccessLevel.ADMIN) {
                    syncManager.startSync()
                }
            }
        }

        // Schedule daily reminder if enabled
        lifecycleScope.launch {
            val isEnabled = preferencesManager.isDailyReminderEnabled.first()
            if (isEnabled) {
                val time = preferencesManager.dailyReminderTime.first()
                com.trackit.app.worker.ReminderScheduler.scheduleReminder(this@MainActivity, time)
            }
        }

        lifecycleScope.launch {
            isSafeToAutoBackup = true
        }

        setContent {
            val themeMode by preferencesManager.themeMode.collectAsState(initial = com.trackit.app.data.local.ThemeMode.SYSTEM)
            val darkTheme = when (themeMode) {
                com.trackit.app.data.local.ThemeMode.SYSTEM -> isSystemInDarkTheme()
                com.trackit.app.data.local.ThemeMode.LIGHT -> false
                com.trackit.app.data.local.ThemeMode.DARK -> true
            }
            
            TrackItTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val updateViewModel: com.trackit.app.updater.UpdateViewModel = androidx.hilt.navigation.compose.hiltViewModel()
                    val updateUiState by updateViewModel.uiState.collectAsState()

                    LaunchedEffect(Unit) {
                        updateViewModel.checkForUpdate(silent = true)
                    }

                    if (updateUiState.updateInfo != null && updateUiState.updateInfo!!.isUpdateAvailable) {
                        com.trackit.app.ui.components.UpdateDialog(
                            updateInfo = updateUiState.updateInfo!!,
                            downloadState = updateUiState.downloadState,
                            onStartDownload = { updateViewModel.startDownload() },
                            onInstall = { updateViewModel.installUpdate(it) },
                            onDismiss = { updateViewModel.dismissUpdateDialog() },
                            onResetDownload = { updateViewModel.resetDownloadState() }
                        )
                    }

                    var biometricError by remember { mutableStateOf<String?>(null) }
                    isBiometricAvailable = remember { checkBiometricAvailability() }
                    
                    val bypassBiometric by preferencesManager.bypassBiometricOnce.collectAsState(initial = false)
                    val isBiometricEnabled by preferencesManager.isBiometricEnabled.collectAsState(initial = false)
                    val hasSeenWelcome by preferencesManager.hasSeenWelcome.collectAsState(initial = false)

                    LaunchedEffect(bypassBiometric) {
                        if (bypassBiometric) {
                            isAuthenticated = true
                            preferencesManager.setBypassBiometricOnce(false)
                        }
                    }

                    val requiresBiometric = isBiometricAvailable && isBiometricEnabled && !bypassBiometric && !isAuthenticated

                    if (!requiresBiometric) {
                        val startVoice = intent.getBooleanExtra("START_VOICE_IMMEDIATELY", false)
                        val navController = rememberNavController()

                        val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                        val isUserLoggedIn = currentUser != null
                        val hasSeenWelcomeFinal = hasSeenWelcome
                        val isAdminEmail = currentUser?.email.equals(com.trackit.app.data.repository.ADMIN_EMAIL, ignoreCase = true)

                        // For non-logged-in users, skip Firestore fetch entirely
                        // For logged-in users, we fetch latest access level
                        var fetchedAccessLevel by remember { mutableStateOf<String?>(if (!isUserLoggedIn) "" else null) }

                        // Fetch latest access level from Firestore on launch (for logged-in users)
                        LaunchedEffect(currentUser?.uid) {
                            if (currentUser != null) {
                                val level = if (isAdminEmail) {
                                    AccessLevel.ADMIN
                                } else {
                                    try {
                                        authRepository.fetchOrCreateUserDoc(currentUser)
                                    } catch (e: Exception) {
                                        // Network error: fall back to locally cached value
                                        android.util.Log.w("MainActivity", "fetchOrCreateUserDoc failed, using cache: ${e.message}")
                                        preferencesManager.accessLevel.first()
                                    }
                                }
                                preferencesManager.setAccessLevel(level)
                                // Start background sync for non-admin content users
                                if (level != AccessLevel.NONE && level != AccessLevel.ADMIN) {
                                    syncManager.startSync()
                                }
                                fetchedAccessLevel = level
                            }
                        }

                        // Show loading spinner while we wait for Firestore response for logged-in user
                        if (isUserLoggedIn && fetchedAccessLevel == null) {
                            androidx.compose.foundation.layout.Box(
                                modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                                contentAlignment = androidx.compose.ui.Alignment.Center
                            ) {
                                androidx.compose.material3.CircularProgressIndicator()
                            }
                            return@Surface
                        }

                        val effectiveAccessLevel = if (isAdminEmail) AccessLevel.ADMIN else (fetchedAccessLevel ?: "")

                        val isExpenseAccess = effectiveAccessLevel in listOf(
                            AccessLevel.EXPENSE,
                            AccessLevel.BOTH,
                            AccessLevel.ADMIN
                        )

                        val startDest = when {
                            !isUserLoggedIn -> {
                                if (!hasSeenWelcomeFinal) Screen.Welcome.route else Screen.Login.route
                            }
                            effectiveAccessLevel == AccessLevel.ADMIN -> Screen.AdminDashboard.route
                            effectiveAccessLevel == AccessLevel.NONE -> Screen.PendingVerification.route
                            startVoice && isExpenseAccess -> Screen.AddTransaction.createRoute(startVoice = true)
                            else -> Screen.Dashboard.route
                        }

                        android.util.Log.d("MainActivity", "startDest=$startDest effectiveLevel=$effectiveAccessLevel isLoggedIn=$isUserLoggedIn")

                        TrackItNavHost(
                            navController = navController,
                            startDestination = startDest,
                            authRepository = authRepository,
                            preferencesManager = preferencesManager,
                            onExportPdf = { title, startDate, endDate, typeFilter ->
                                exportPdf(title, startDate, endDate, typeFilter)
                            },
                            onExportCsv = { title, startDate, endDate, typeFilter ->
                                exportCsv(title, startDate, endDate, typeFilter)
                            }
                        )
                    } else {
                        BiometricLockScreen(
                            onAuthenticate = {
                                showBiometricPrompt(
                                    onSuccess = { isAuthenticated = true },
                                    onError = { biometricError = it }
                                )
                            },
                            errorMessage = biometricError
                        )

                        // Auto-trigger biometric on first display
                        LaunchedEffect(Unit) {
                            if (!bypassBiometric) {
                                showBiometricPrompt(
                                    onSuccess = { isAuthenticated = true },
                                    onError = { biometricError = it }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkBiometricAvailability(): Boolean {
        val biometricManager = BiometricManager.from(this)
        return biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun showBiometricPrompt(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val executor = ContextCompat.getMainExecutor(this)

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                    onError(errString.toString())
                }
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                onError("Autentikasi gagal. Coba lagi.")
            }
        }

        // Start cloud sync listener if online mode is enabled and user has valid license
        lifecycleScope.launch {
            val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            val accessLevel = preferencesManager.accessLevel.first()
            if (user != null && accessLevel != AccessLevel.NONE && accessLevel.isNotEmpty()) {
                syncManager.startSync()
            }
        }

        val biometricPrompt = BiometricPrompt(this, executor, callback)

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Autentikasi Diperlukan")
            .setSubtitle("Gunakan sidik jari atau PIN/Sandi untuk masuk")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        biometricPrompt.authenticate(promptInfo)
    }

    private fun seedCategories() {
        lifecycleScope.launch {
            if (categoryRepository.getCount() == 0) {
                categoryRepository.insertAll(com.trackit.app.data.local.TrackItDatabase.getDefaultCategories())
            }
            // Only seed local default account when offline; online accounts come from sync (M-9)
            if (com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null) {
                accountRepository.ensureDefaultAccount(syncToCloud = false)
            }
        }
    }

    private fun scheduleWorkers() {
        val workManager = WorkManager.getInstance(this)

        // Budget Check - Every 6 hours
        val budgetWork = PeriodicWorkRequestBuilder<BudgetCheckWorker>(
            6, TimeUnit.HOURS
        ).setConstraints(
            Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
        ).build()

        workManager.enqueueUniquePeriodicWork(
            BudgetCheckWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            budgetWork
        )

        // Recurring Transactions - Daily
        val recurringWork = PeriodicWorkRequestBuilder<RecurringTransactionWorker>(
            1, TimeUnit.DAYS
        ).setConstraints(
            Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
        ).build()

        workManager.enqueueUniquePeriodicWork(
            RecurringTransactionWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            recurringWork
        )
    }

    private suspend fun getExportableTransactions(startDate: Long, endDate: Long): List<com.trackit.app.data.local.entity.TransactionEntity> {
        val incTransfers = preferencesManager.includeTransfersInAnalytics.first()
        val incAdjustments = preferencesManager.includeAdjustmentsInAnalytics.first()
        val all = transactionRepository.getTransactionsByDateRange(startDate, endDate)
        val filtered = all.filter { tx ->
            (incAdjustments || !tx.isAdjustment) &&
                (incTransfers || tx.transferId.isNullOrBlank())
        }
        return if (incTransfers) {
            com.trackit.app.data.repository.TransferPresentationHelper.dedupeTransferPairs(filtered)
        } else {
            filtered
        }
    }

    private fun exportPdf(
        title: String = "Laporan Keuangan",
        startDate: Long = DateUtils.getStartOfMonth(),
        endDate: Long = DateUtils.getEndOfMonth(),
        typeFilter: String = "ALL"
    ) {
        lifecycleScope.launch {
            val isExpenseOnly = preferencesManager.isExpenseOnlyMode.first()
            val transactions = getExportableTransactions(startDate, endDate)
            val categories = categoryRepository.getAllCategories().first()
            val categoryMap = categories.associateBy { it.id }

            PdfExporter.exportReport(
                context = this@MainActivity,
                transactions = transactions,
                categories = categoryMap,
                title = title,
                startDate = startDate,
                endDate = endDate,
                typeFilter = typeFilter,
                showIncomeColumn = !isExpenseOnly
            )
        }
    }

    private fun exportCsv(
        title: String = "Laporan Keuangan",
        startDate: Long = DateUtils.getStartOfMonth(),
        endDate: Long = DateUtils.getEndOfMonth(),
        typeFilter: String = "ALL"
    ) {
        lifecycleScope.launch {
            val isExpenseOnly = preferencesManager.isExpenseOnlyMode.first()
            val transactions = getExportableTransactions(startDate, endDate)
            val categories = categoryRepository.getAllCategories().first()
            val categoryMap = categories.associateBy { it.id }

            CsvExporter.exportReport(
                context = this@MainActivity,
                transactions = transactions,
                categories = categoryMap,
                title = title,
                startDate = startDate,
                endDate = endDate,
                typeFilter = typeFilter,
                showIncomeColumn = !isExpenseOnly
            )
        }
    }

    override fun onResume() {
        super.onResume()
        isGoingToSystemSettings = false
        nfcReaderManager.enableReaderMode(this)
        
        lifecycleScope.launch {
            val pendingRestore = preferencesManager.pendingRestore.first()
            if (pendingRestore && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
                preferencesManager.setPendingRestore(false)
                preferencesManager.setBypassBiometricOnce(true)
                
                BackupManager.isRestoring = true
                BackupManager.restoreFromAutoBackup(this@MainActivity)
                
                val pm = packageManager
                val restartIntent = pm.getLaunchIntentForPackage(packageName)
                val mainIntent = android.content.Intent.makeRestartActivityTask(restartIntent!!.component)
                startActivity(mainIntent)
                Runtime.getRuntime().exit(0)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        nfcReaderManager.disableReaderMode(this)
    }

    override fun onStop() {
        super.onStop()
        // Only perform auto-backup when database is populated or safe
        if (isSafeToAutoBackup && !BackupManager.isRestoring) {
            BackupManager.autoBackup(this)
        }
        
        // Lock the app when it goes to background, unless going to settings
        if (isBiometricAvailable && !isGoingToSystemSettings) {
            isAuthenticated = false
        }
    }
}
