package com.trackit.app.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trackit.app.data.local.dao.AccountWithBalance
import com.trackit.app.data.local.entity.AccountKind
import com.trackit.app.util.CurrencyUtils
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtScreen(
    onOpenDrawer: () -> Unit,
    onAddDebtContact: () -> Unit,
    onEditDebtContact: (accountId: String) -> Unit,
    onSettleDebt: (debtAccountId: String, suggestedAmount: Double, theyOwe: Boolean) -> Unit,
    viewModel: AccountsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmDeleteDebt by remember { mutableStateOf<AccountWithBalance?>(null) }
    var confirmForgiveDebt by remember { mutableStateOf<AccountWithBalance?>(null) }

    LaunchedEffect(uiState.message, uiState.errorMessage) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessages()
        }
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessages()
        }
    }

    val totalTheyOwe = uiState.theyOweAccounts.sumOf { abs(it.totalBalance) }
    val totalIOwe = uiState.iOweAccounts.sumOf { abs(it.totalBalance) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Hutang & Piutang", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu")
                    }
                },
                actions = {
                    IconButton(onClick = onAddDebtContact) {
                        Icon(Icons.Default.PersonAdd, contentDescription = "Tambah Kontak Hutang")
                    }
                }
            )
        }
    ) { padding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Summary Row: Piutang vs Hutang
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0xFF2E7D32).copy(alpha = 0.12f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "PIUTANG",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF2E7D32),
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = CurrencyUtils.formatRupiah(totalTheyOwe),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF2E7D32)
                                )
                            }
                        }
                        Card(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "HUTANG",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = CurrencyUtils.formatRupiah(totalIOwe),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                if (uiState.theyOweAccounts.isEmpty() && uiState.iOweAccounts.isEmpty() && uiState.settledDebtAccounts.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PeopleOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Belum ada kontak hutang atau piutang",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Tambahkan kontak untuk melacak pinjaman & cicilan melalui transfer.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                FilledTonalButton(
                                    onClick = onAddDebtContact,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Tambah Kontak")
                                }
                            }
                        }
                    }
                } else {
                    if (uiState.theyOweAccounts.isNotEmpty()) {
                        item {
                            Text(
                                text = "Piutang (Mereka berhutang)",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF2E7D32),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                        items(uiState.theyOweAccounts, key = { it.account.id }) { debt ->
                            DebtRowCard(
                                item = debt,
                                label = "Piutang",
                                badgeColor = Color(0xFF2E7D32),
                                onSettle = { onSettleDebt(debt.account.id, abs(debt.totalBalance), true) },
                                onForgive = { confirmForgiveDebt = debt },
                                onEdit = { onEditDebtContact(debt.account.id) },
                                onDelete = { confirmDeleteDebt = debt }
                            )
                        }
                    }
                    if (uiState.iOweAccounts.isNotEmpty()) {
                        item {
                            Text(
                                text = "Hutang (Saya berhutang)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                        items(uiState.iOweAccounts, key = { it.account.id }) { debt ->
                            DebtRowCard(
                                item = debt,
                                label = "Hutang",
                                badgeColor = MaterialTheme.colorScheme.error,
                                onSettle = { onSettleDebt(debt.account.id, abs(debt.totalBalance), false) },
                                onForgive = { confirmForgiveDebt = debt },
                                onEdit = { onEditDebtContact(debt.account.id) },
                                onDelete = { confirmDeleteDebt = debt }
                            )
                        }
                    }
                    if (uiState.settledDebtAccounts.isNotEmpty()) {
                        item {
                            Text(
                                text = "Lunas",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                        items(uiState.settledDebtAccounts, key = { it.account.id }) { debt ->
                            DebtRowCard(
                                item = debt,
                                label = "Lunas",
                                badgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                onSettle = {},
                                onForgive = {},
                                onEdit = { onEditDebtContact(debt.account.id) },
                                onDelete = { confirmDeleteDebt = debt }
                            )
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    confirmDeleteDebt?.let { debt ->
        AlertDialog(
            onDismissRequest = { confirmDeleteDebt = null },
            title = { Text("Hapus Kontak") },
            text = { Text("Yakin ingin menghapus '${debt.account.name}'? Transaksi dan transfer yang terhubung ke kontak ini juga akan ikut dihapus.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAccount(debt.account.id)
                    confirmDeleteDebt = null
                }) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDebt = null }) { Text("Batal") }
            }
        )
    }

    confirmForgiveDebt?.let { debt ->
        AlertDialog(
            onDismissRequest = { confirmForgiveDebt = null },
            title = { Text("Ikhlaskan Sisa Hutang/Piutang") },
            text = {
                Text("Catat penyesuaian sebesar ${CurrencyUtils.formatRupiah(abs(debt.totalBalance))} untuk menolkan saldo '${debt.account.name}'?")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.forgiveDebt(debt.account.id)
                    confirmForgiveDebt = null
                }) {
                    Text("Ikhlaskan", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmForgiveDebt = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun DebtRowCard(
    item: AccountWithBalance,
    label: String,
    badgeColor: Color,
    onSettle: () -> Unit,
    onForgive: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(badgeColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Person, null, tint = badgeColor, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.account.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor
                )
            }
            Text(
                text = CurrencyUtils.formatRupiah(abs(item.totalBalance)),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = badgeColor
            )
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Opsi")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (abs(item.totalBalance) > 0.0) {
                        DropdownMenuItem(
                            text = { Text("Lunasi via Transfer") },
                            leadingIcon = { Icon(Icons.Default.SwapHoriz, null) },
                            onClick = {
                                menuExpanded = false
                                onSettle()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Ikhlaskan") },
                            leadingIcon = { Icon(Icons.Default.CheckCircleOutline, null) },
                            onClick = {
                                menuExpanded = false
                                onForgive()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Edit Kontak") },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Hapus", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}
