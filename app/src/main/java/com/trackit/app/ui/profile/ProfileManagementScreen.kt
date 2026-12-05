package com.trackit.app.ui.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trackit.app.data.local.PreferencesManager
import com.trackit.app.data.local.entity.CategoryEntity
import com.trackit.app.data.local.entity.ProfileEntity
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.repository.AccessLevel
import com.trackit.app.data.repository.CategoryRepository
import com.trackit.app.data.repository.ProfileRepository
import com.trackit.app.data.repository.TransactionRepository
import com.trackit.app.util.CategoryIconMapper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

// â”€â”€â”€ ViewModel â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

data class ProfileManagementUiState(
    val profiles: List<ProfileEntity> = emptyList(),
    val activeProfileId: Long = 1L,
    val accessLevel: String = AccessLevel.NONE,
    val isLoading: Boolean = true
)

@HiltViewModel
class ProfileManagementViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileManagementUiState())
    val uiState: StateFlow<ProfileManagementUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                profileRepository.getAllProfiles(),
                preferencesManager.activeProfileId,
                preferencesManager.accessLevel
            ) { profiles, activeId, accessLevel ->
                ProfileManagementUiState(
                    profiles = profiles,
                    activeProfileId = activeId,
                    accessLevel = accessLevel,
                    isLoading = false
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    fun saveProfile(profile: ProfileEntity) {
        viewModelScope.launch {
            if (profile.id == 0L) {
                val newId = profileRepository.insert(profile)
                // Seed default categories untuk expense profile
                val defaults = com.trackit.app.data.local.TrackItDatabase
                    .getDefaultCategories()
                    .map { it.copy(profileId = newId) }
                categoryRepository.insertAll(defaults)
                // Jadikan profil yang baru dibuat sebagai profil aktif
                preferencesManager.setActiveProfileId(newId)
            } else {
                profileRepository.update(profile)
            }
        }
    }

    fun deleteProfile(profile: ProfileEntity) {
        viewModelScope.launch {
            val state = _uiState.value
            if (state.profiles.size <= 1) return@launch // Can't delete last profile

            // If deleting the active profile, switch to first remaining profile
            if (profile.id == state.activeProfileId) {
                val fallback = state.profiles.first { it.id != profile.id }
                preferencesManager.setActiveProfileId(fallback.id)
            }
            profileRepository.delete(profile)
        }
    }

    fun switchProfile(profileId: Long) {
        viewModelScope.launch {
            preferencesManager.setActiveProfileId(profileId)
        }
    }
}

// â”€â”€â”€ Profile Icon & Color Palette â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

private val profileColors = listOf(
    "#1565C0", "#D32F2F", "#2E7D32", "#E65100",
    "#6A1B9A", "#00838F", "#795548", "#37474F",
    "#C62828", "#283593", "#00695C", "#F9A825"
)

private val profileIcons = listOf(
    "person", "work", "home", "favorite",
    "groups", "school", "savings", "storefront",
    "fitness_center", "spa", "pets", "star"
)

// â”€â”€â”€ Screen â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileManagementScreen(
    onNavigateBack: () -> Unit,
    initialMode: String? = null,
    onProfileCreated: (() -> Unit)? = null,
    viewModel: ProfileManagementViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var selectedProfile by remember { mutableStateOf<ProfileEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf<ProfileEntity?>(null) }
    var lockedAlertMessage by remember { mutableStateOf<String?>(null) }
    var autoOpenedDialog by remember { mutableStateOf(false) }

    // Wait until loading is done, then give Firestore sync a moment to populate
    // local DB before deciding whether to auto-open the create-profile dialog.
    // Without the delay, the check runs while Room is still empty (sync in flight)
    // and incorrectly triggers the dialog for users who already have profiles.
    LaunchedEffect(uiState.isLoading, uiState.accessLevel, initialMode) {
        if (!uiState.isLoading && !autoOpenedDialog) {
            // Grace period: allow Firestore sync to land before deciding
            delay(1500L)
            val hasAllowedProfile = uiState.profiles.isNotEmpty()
            if (!hasAllowedProfile) {
                autoOpenedDialog = true
                selectedProfile = ProfileEntity(
                    name = "",
                    iconName = "person",
                    colorHex = "#1565C0",
                    mode = "EXPENSE"
                )
                showDialog = true
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        topBar = {
            TopAppBar(
                title = { Text("Manajemen Profil", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Kembali")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    selectedProfile = ProfileEntity(
                        name = "",
                        iconName = "person",
                        colorHex = "#1565C0",
                        mode = "EXPENSE"
                    )
                    showDialog = true
                },
                icon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                text = { Text("Profil Baru") }
            )
        }
    ) { padding ->
        if (uiState.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "Profil yang tersimpan",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            items(uiState.profiles) { profile ->
                val isActive = profile.id == uiState.activeProfileId
                val isAllowed = uiState.accessLevel in listOf(AccessLevel.EXPENSE, AccessLevel.BOTH, AccessLevel.ADMIN)

                val containerColor by animateColorAsState(
                    targetValue = if (isActive) MaterialTheme.colorScheme.primaryContainer
                                  else if (!isAllowed) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                  else MaterialTheme.colorScheme.surface,
                    animationSpec = tween(300),
                    label = "profile_card_color"
                )

                ElevatedCard(
                    shape = RoundedCornerShape(24.dp),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = if (isActive) 2.dp else 1.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = containerColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (isAllowed) {
                                viewModel.switchProfile(profile.id)
                            } else {
                                lockedAlertMessage = "Lisensi akun Anda saat ini (${uiState.accessLevel}) belum memiliki akses penuh. Silakan hubungi Admin untuk aktivasi lisensi."
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Profile Icon Circle
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (isAllowed) CategoryIconMapper.parseColor(profile.colorHex) else Color.Gray),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (!isAllowed) Icons.Default.Lock else CategoryIconMapper.getIcon(profile.iconName),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (!isAllowed) {
                                    Spacer(Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            "Terkunci ðŸ”’",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (isActive) {
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "Aktif Sekarang",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else if (!isAllowed) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Butuh aktivasi akses",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Edit button
                        if (isAllowed) {
                            IconButton(
                                onClick = {
                                    selectedProfile = profile
                                    showDialog = true
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                        }

                        // Delete button (only show if more than 1 profile)
                        if (uiState.profiles.size > 1) {
                            IconButton(
                                onClick = { showDeleteConfirm = profile },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // Profile Form Dialog
    if (showDialog && selectedProfile != null) {
        ProfileFormDialog(
            profile = selectedProfile!!,
            onDismiss = { showDialog = false },
            onSave = { updated ->
                val shouldTriggerCreated = autoOpenedDialog || uiState.profiles.isEmpty()
                viewModel.saveProfile(updated)
                showDialog = false
                if (shouldTriggerCreated) {
                    if (onProfileCreated != null) {
                        onProfileCreated()
                    } else {
                        onNavigateBack()
                    }
                }
            }
        )
    }

    // Delete Confirm Dialog
    showDeleteConfirm?.let { profile ->
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = null },
            title = { Text("Hapus Profil?") },
            text = { Text("Profil \"${profile.name}\" beserta semua kategorinya akan dihapus. Transaksi tidak akan hilang.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteProfile(profile)
                        showDeleteConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = null }) { Text("Batal") }
            }
        )
    }

    // Locked Alert Dialog
    lockedAlertMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { lockedAlertMessage = null },
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Fitur Terkunci", fontWeight = FontWeight.Bold) },
            text = { Text(msg) },
            confirmButton = {
                Button(onClick = { lockedAlertMessage = null }) {
                    Text("Mengerti")
                }
            }
        )
    }
}

// â”€â”€â”€ Profile Form Dialog â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileFormDialog(
    profile: ProfileEntity,
    onDismiss: () -> Unit,
    onSave: (ProfileEntity) -> Unit
) {
    var name by remember { mutableStateOf(profile.name) }
    var selectedIcon by remember { mutableStateOf(profile.iconName) }
    var selectedColor by remember { mutableStateOf(profile.colorHex) }
    var submitted by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text(if (profile.id == 0L) "Buat Profil Baru" else "Edit Profil", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Preview
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(CategoryIconMapper.parseColor(selectedColor)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = CategoryIconMapper.getIcon(selectedIcon),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                // Name
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; submitted = false },
                    label = { Text("Nama Profil") },
                    isError = submitted && name.isBlank(),
                    supportingText = { if (submitted && name.isBlank()) Text("Nama profil tidak boleh kosong") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                // Color Picker
                Text("Warna Profil", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    items(profileColors) { colorHex ->
                        val isSelected = selectedColor == colorHex
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(CategoryIconMapper.parseColor(colorHex))
                                .clickable { selectedColor = colorHex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }

                // Icon Picker
                Text("Ikon Profil", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(profileIcons) { iconName ->
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selectedIcon == iconName) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable { selectedIcon = iconName },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = CategoryIconMapper.getIcon(iconName),
                                contentDescription = null,
                                tint = if (selectedIcon == iconName) MaterialTheme.colorScheme.onPrimaryContainer
                                       else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

            }
        },
        confirmButton = {
            Button(
                onClick = {
                    submitted = true
                    if (name.isNotBlank()) {
                        val savedProfile = profile.copy(
                            name = name.trim(),
                            iconName = selectedIcon,
                            colorHex = selectedColor,
                            mode = "EXPENSE"
                        )
                        onSave(savedProfile)
                    }
                }
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
