package com.trackit.app.ui.accounts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trackit.app.data.repository.TransferPresentationHelper
import com.trackit.app.util.CurrencyUtils
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdjustBalanceScreen(
    accountId: String,
    onNavigateBack: () -> Unit,
    viewModel: AccountsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var accountName by remember { mutableStateOf("") }
    var currentBalance by remember { mutableStateOf(0.0) }
    var targetBalanceText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    LaunchedEffect(accountId) {
        viewModel.getAccountWithBalanceById(accountId)?.let { acc ->
            accountName = acc.account.name
            currentBalance = acc.totalBalance
            targetBalanceText = acc.totalBalance.toLong().toString()
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessages()
        }
    }

    val parsedTargetBalance = targetBalanceText.toDoubleOrNull()
    val isTargetInvalid = targetBalanceText.isNotBlank() && parsedTargetBalance == null
    val targetBalance = parsedTargetBalance ?: currentBalance
    val delta = TransferPresentationHelper.calculateAdjustmentDelta(currentBalance, targetBalance)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Sesuaikan Saldo", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = accountName.ifEmpty { "Dompet" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Saldo tercatat saat ini: ${CurrencyUtils.formatRupiah(currentBalance)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = targetBalanceText,
                onValueChange = { input -> targetBalanceText = input.filter { it.isDigit() || it == '-' } },
                label = { Text("Saldo Aktual (Rp)") },
                isError = isTargetInvalid,
                supportingText = {
                    if (isTargetInvalid) Text("Format angka tidak valid")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Live delta badge
            if (abs(delta) >= 0.01) {
                val isPositive = delta > 0
                val badgeColor = if (isPositive) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = badgeColor.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Selisih penyesuaian: ${if (isPositive) "+" else "-"} ${CurrencyUtils.formatRupiah(abs(delta))}",
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            } else {
                Text(
                    text = "Tidak ada selisih saldo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Catatan (opsional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Transaksi penyesuaian ditandai khusus agar tidak mengotori grafik pengeluaran/pemasukan bulanan.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = {
                    viewModel.adjustBalance(
                        accountId = accountId,
                        targetBalance = targetBalance,
                        note = note,
                        onSaved = onNavigateBack
                    )
                },
                enabled = !isTargetInvalid && targetBalanceText.isNotBlank() && abs(delta) >= 0.01,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Simpan Penyesuaian", fontWeight = FontWeight.Bold)
            }
        }
    }
}
