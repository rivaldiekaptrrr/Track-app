package com.trackit.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

private data class DrawerNavItem(
    val route: String? = null,
    val label: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector,
    val onClick: () -> Unit
)

@Composable
fun TrackItDrawerContent(
    currentRoute: String?,
    displayName: String,
    email: String?,
    photoUrl: String?,
    isOnline: Boolean,
    isDarkTheme: Boolean,
    isNfcSupported: Boolean,
    onNavigate: (String) -> Unit,
    onOpenNfc: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenRestore: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onAuthAction: () -> Unit
) {
    val activeBase = currentRoute?.substringBefore("?")?.substringBefore("/")

    val primaryItems = buildList {
        add(
            DrawerNavItem(
                route = Screen.Dashboard.route,
                label = "Beranda",
                activeIcon = Icons.Filled.Home,
                inactiveIcon = Icons.Outlined.Home,
                onClick = { onNavigate(Screen.Dashboard.route) }
            )
        )
        add(
            DrawerNavItem(
                route = Screen.Transactions.route,
                label = "Transaksi",
                activeIcon = Icons.Filled.ReceiptLong,
                inactiveIcon = Icons.Outlined.ReceiptLong,
                onClick = { onNavigate(Screen.Transactions.route) }
            )
        )
        add(
            DrawerNavItem(
                route = Screen.CategoryBudget.route,
                label = "Budget Kategori",
                activeIcon = Icons.Filled.PieChart,
                inactiveIcon = Icons.Outlined.PieChart,
                onClick = { onNavigate(Screen.CategoryBudget.route) }
            )
        )
        add(
            DrawerNavItem(
                route = Screen.CustomKeywords.route,
                label = "Manajemen Kategori",
                activeIcon = Icons.Filled.Category,
                inactiveIcon = Icons.Outlined.Category,
                onClick = { onNavigate(Screen.CustomKeywords.route) }
            )
        )
        add(
            DrawerNavItem(
                route = Screen.Accounts.route,
                label = "Dompet",
                activeIcon = Icons.Filled.AccountBalanceWallet,
                inactiveIcon = Icons.Outlined.AccountBalanceWallet,
                onClick = { onNavigate(Screen.Accounts.route) }
            )
        )
        add(
            DrawerNavItem(
                route = Screen.Debts.route,
                label = "Hutang & Piutang",
                activeIcon = Icons.Filled.People,
                inactiveIcon = Icons.Outlined.PeopleOutline,
                onClick = { onNavigate(Screen.Debts.route) }
            )
        )
        add(
            DrawerNavItem(
                route = Screen.Chart.route,
                label = "Statistik",
                activeIcon = Icons.Filled.BarChart,
                inactiveIcon = Icons.Outlined.BarChart,
                onClick = { onNavigate(Screen.Chart.route) }
            )
        )
        if (isNfcSupported) {
            add(
                DrawerNavItem(
                    label = "Cek Saldo e-Money (NFC)",
                    activeIcon = Icons.Filled.Nfc,
                    inactiveIcon = Icons.Outlined.Nfc,
                    onClick = onOpenNfc
                )
            )
        }
        add(
            DrawerNavItem(
                label = "Ekspor Laporan",
                activeIcon = Icons.Filled.PictureAsPdf,
                inactiveIcon = Icons.Outlined.PictureAsPdf,
                onClick = onOpenExport
            )
        )
    }

    ModalDrawerSheet(
        modifier = Modifier.width(304.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Gradient Header Banner (Ocean Cyan -> Electric Sapphire)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF0891B2), // Ocean Turquoise Cyan
                                Color(0xFF2563EB)  // Electric Sapphire Blue
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 22.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.2f))
                            .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = photoUrl,
                                contentDescription = "Avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!email.isNullOrBlank()) {
                            Text(
                                text = email,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White.copy(alpha = 0.22f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isOnline) Color(0xFF4ADE80) else Color(0xFFCBD5E1))
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isOnline) "Online" else "Offline",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Scrollable Navigation Items
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                primaryItems.forEach { item ->
                    val isSelected = item.route != null && activeBase == item.route.substringBefore("?")
                    DrawerRow(
                        label = item.label,
                        icon = if (isSelected) item.activeIcon else item.inactiveIcon,
                        isSelected = isSelected,
                        onClick = item.onClick
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )

                DrawerRow(
                    label = "Pulihkan Data (.db)",
                    icon = Icons.Outlined.SettingsBackupRestore,
                    isSelected = false,
                    onClick = onOpenRestore
                )
                DrawerRow(
                    label = "Pengaturan",
                    icon = if (activeBase == Screen.Settings.route) Icons.Filled.Settings else Icons.Outlined.Settings,
                    isSelected = activeBase == Screen.Settings.route,
                    onClick = { onNavigate(Screen.Settings.route) }
                )
            }

            // Pinned Footer: Dark mode toggle + Sign Out / Masuk Cloud
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleDarkMode)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isDarkTheme) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                            contentDescription = "Dark mode",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = "Dark mode",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = if (isDarkTheme) "Dark" else "Light",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onAuthAction)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isOnline) Icons.AutoMirrored.Outlined.Logout else Icons.AutoMirrored.Outlined.Login,
                        contentDescription = if (isOnline) "Sign Out" else "Masuk Cloud",
                        tint = if (isOnline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = if (isOnline) "Sign Out" else "Masuk Cloud",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isOnline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerRow(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        Color.Transparent
    }
    val contentColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = if (isSelected) label.uppercase() else label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
