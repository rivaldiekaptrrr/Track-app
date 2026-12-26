package com.trackit.app.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trackit.app.data.local.entity.AccountKind
import com.trackit.app.util.CategoryIconMapper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountFormScreen(
    accountId: String?,
    initialKind: String = AccountKind.REGULAR,
    onNavigateBack: () -> Unit,
    viewModel: AccountsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var name by remember { mutableStateOf("") }
    var initialBalanceText by remember { mutableStateOf("0") }
    var selectedIcon by remember { mutableStateOf(if (initialKind == AccountKind.DEBT) "person" else "account_balance_wallet") }
    var selectedColor by remember { mutableStateOf(if (initialKind == AccountKind.DEBT) "#6D4C41" else "#1565C0") }
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    var excludeFromAll by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(initialKind) }
    var groupExpanded by remember { mutableStateOf(false) }

    val iconChoices = remember {
        listOf("account_balance_wallet", "account_balance", "payments", "credit_card", "savings", "trending_up", "shopping_bag", "home")
    }
    val colorChoices = remember {
        listOf("#1565C0", "#2E7D32", "#00838F", "#E8963B", "#C24D6E", "#7B61D9", "#3D6373", "#6D4C41")
    }

    LaunchedEffect(accountId) {
        if (!accountId.isNullOrBlank()) {
            viewModel.getAccountById(accountId)?.let { acc ->
                name = acc.name
                initialBalanceText = acc.initialBalance.toLong().toString()
                selectedIcon = acc.iconName
                selectedColor = acc.colorHex
                selectedGroupId = acc.groupId
                excludeFromAll = acc.excludeFromAllAccounts
                kind = acc.kind
            }
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessages()
        }
    }

    val isDebt = kind == AccountKind.DEBT
    val titleText = when {
        accountId != null && isDebt -> "Edit Kontak Hutang"
        accountId != null -> "Edit Dompet"
        isDebt -> "Tambah Kontak Hutang"
        else -> "Tambah Dompet"
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(titleText, fontWeight = FontWeight.SemiBold) },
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
                label = { Text(if (isDebt) "Nama Orang / Pihak" else "Nama Dompet (mis. BCA, GoPay, Tunai)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (!isDebt) {
                val parsedInitialBalance = initialBalanceText.toDoubleOrNull()
                val isInitialBalanceInvalid = initialBalanceText.isNotBlank() && parsedInitialBalance == null
                OutlinedTextField(
                    value = initialBalanceText,
                    onValueChange = { input -> initialBalanceText = input.filter { it.isDigit() || it == '-' } },
                    label = { Text("Saldo Awal (Rp)") },
                    isError = isInitialBalanceInvalid,
                    supportingText = {
                        if (isInitialBalanceInvalid) Text("Format angka tidak valid")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Ikon", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(iconChoices) { iconKey ->
                        val isSelected = selectedIcon == iconKey
                        val color = CategoryIconMapper.parseColor(selectedColor)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) color.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant)
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) color else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedIcon = iconKey },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = CategoryIconMapper.getIcon(iconKey),
                                contentDescription = iconKey,
                                tint = if (isSelected) color else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text("Warna", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(colorChoices) { hex ->
                        val color = CategoryIconMapper.parseColor(hex)
                        val isSelected = selectedColor.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(color)
                                .clickable { selectedColor = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                if (uiState.allGroups.isNotEmpty()) {
                    val selectedGroupName = uiState.allGroups.find { it.id == selectedGroupId }?.name ?: "Tanpa Grup"
                    ExposedDropdownMenuBox(
                        expanded = groupExpanded,
                        onExpandedChange = { groupExpanded = !groupExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedGroupName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Grup Dompet") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = groupExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = groupExpanded,
                            onDismissRequest = { groupExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Tanpa Grup") },
                                onClick = {
                                    selectedGroupId = null
                                    groupExpanded = false
                                }
                            )
                            uiState.allGroups.forEach { group ->
                                DropdownMenuItem(
                                    text = { Text(group.name) },
                                    onClick = {
                                        selectedGroupId = group.id
                                        groupExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sembunyikan dari Total Saldo Aktif",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Cocok untuk tabungan atau dana darurat",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = excludeFromAll,
                        onCheckedChange = { excludeFromAll = it }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val isBalanceValid = isDebt || initialBalanceText.isBlank() || initialBalanceText.toDoubleOrNull() != null
            Button(
                onClick = {
                    val initialBal = if (initialBalanceText.isBlank()) 0.0 else initialBalanceText.toDoubleOrNull() ?: return@Button
                    viewModel.saveAccount(
                        existingId = accountId?.takeIf { it.isNotBlank() },
                        name = name,
                        initialBalance = initialBal,
                        iconName = selectedIcon,
                        colorHex = selectedColor,
                        groupId = selectedGroupId,
                        excludeFromAllAccounts = excludeFromAll,
                        kind = kind,
                        onSaved = onNavigateBack
                    )
                },
                enabled = isBalanceValid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        }
    }
}
