package com.trackit.app.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountGroupFormScreen(
    groupId: String?,
    onNavigateBack: () -> Unit,
    viewModel: AccountsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var name by remember { mutableStateOf("") }
    var selectedAccountIds by remember { mutableStateOf(setOf<String>()) }
    var initializedSelection by remember { mutableStateOf(false) }

    LaunchedEffect(groupId, uiState.allRegularAccounts) {
        if (!groupId.isNullOrBlank() && !initializedSelection && uiState.allRegularAccounts.isNotEmpty()) {
            viewModel.getGroupById(groupId)?.let { group ->
                name = group.name
            }
            selectedAccountIds = uiState.allRegularAccounts
                .filter { it.account.groupId == groupId }
                .map { it.account.id }
                .toSet()
            initializedSelection = true
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessages()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (groupId.isNullOrBlank()) "Tambah Grup Dompet" else "Edit Grup Dompet",
                        fontWeight = FontWeight.SemiBold
                    )
                },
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama Grup (mis. Bank, E-Wallet, Tabungan)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Pilih Dompet Anggota",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            if (uiState.allRegularAccounts.isEmpty()) {
                Text(
                    text = "Belum ada dompet yang dapat dimasukkan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                uiState.allRegularAccounts.forEach { acc ->
                    val checked = selectedAccountIds.contains(acc.account.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedAccountIds = if (checked) {
                                    selectedAccountIds - acc.account.id
                                } else {
                                    selectedAccountIds + acc.account.id
                                }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedAccountIds = if (isChecked) {
                                    selectedAccountIds + acc.account.id
                                } else {
                                    selectedAccountIds - acc.account.id
                                }
                            }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(acc.account.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    viewModel.saveGroup(
                        existingId = groupId?.takeIf { it.isNotBlank() },
                        name = name,
                        memberAccountIds = selectedAccountIds.toList(),
                        onSaved = onNavigateBack
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Simpan Grup", fontWeight = FontWeight.Bold)
            }
        }
    }
}
