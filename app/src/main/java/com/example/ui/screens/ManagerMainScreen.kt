package com.example.ui


import com.example.ui.LogoutConfirmDialog
import com.example.ui.NavLabel
import com.example.ui.CappedNavFontScale
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel

// --- 5.3 MANAGER MAIN SCREEN ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManagerMainScreen(
    viewModel: AppViewModel,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAnnouncementDialog by remember { mutableStateOf(false) }
    var showAnnouncementsScreen by remember { mutableStateOf(false) }
    var showMenuScreen by remember { mutableStateOf(false) }
    var showStationsScreen by remember { mutableStateOf(false) }
    var showBoardScreen by remember { mutableStateOf(false) }
    val approvedCallInfo by viewModel.approvedCallEvent.collectAsStateWithLifecycle()
    val userBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val announcements by viewModel.announcements.collectAsStateWithLifecycle()
    val currentUserId = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.startAnnouncementsListener()
    }

    val unreadManagementCount = remember(announcements, currentUserId, userBranchId) {
        announcements.count { a ->
            val isForManager = a.targetType == "all_staff" ||
                    a.targetType == "all" ||
                    (a.targetType == "branch" && (a.branchId == userBranchId || a.targetBranchId == userBranchId || a.branchId == "all")) ||
                    a.targetUserUid == currentUserId ||
                    a.targetUserId == currentUserId
            isForManager && a.isManagement() && !a.readUids.contains(currentUserId)
        }
    }

    if (showSettings) {
        BackHandler {
            showSettings = false
        }
        SettingsScreen(onBackClick = { showSettings = false }, modifier = modifier)
        return
    }

    // F4: müdür panosu (sayaçlar, gecikmiş fişler, onay bekleyen QR, masalar); istasyonlara geçiş içinden.
    if (showBoardScreen && com.example.utils.FeatureFlags.ORDERS_ENABLED) {
        ManagerBoardScreen(
            viewModel = viewModel, branchId = userBranchId,
            onBack = { showBoardScreen = false },
            onOpenStations = { showBoardScreen = false; showStationsScreen = true },
            modifier = modifier
        )
        return
    }

    // F3: istasyon panosu (mutfak/bar seçilir; eylemler müdür uid'siyle kaydedilir).
    if (showStationsScreen && com.example.utils.FeatureFlags.ORDERS_ENABLED) {
        StationPickerScreen(viewModel = viewModel, fixedBranchId = userBranchId, onBack = { showStationsScreen = false }, modifier = modifier)
        return
    }

    // F2: yalnızca okuma + tükendi anahtarı (bayrak kapalıyken simge de yok).
    if (showMenuScreen && com.example.utils.FeatureFlags.ORDERS_ENABLED) {
        MenuScreen(viewModel = viewModel, branchId = userBranchId, onBack = { showMenuScreen = false }, modifier = modifier)
        return
    }

    if (showAnnouncementsScreen) {
        BackHandler {
            showAnnouncementsScreen = false
        }
        ManagerAnnouncementsScreen(
            viewModel = viewModel,
            onBackClick = { showAnnouncementsScreen = false },
            onSendNewAnnouncement = {
                showAnnouncementDialog = true
            },
            modifier = modifier
        )
        return
    }

    BackHandler {
        if (selectedTab != 0) {
            selectedTab = 0
        } else {
            showExitDialog = true
        }
    }

    var showLogoutDialog by remember { mutableStateOf(false) }
    if (showLogoutDialog) {
        LogoutConfirmDialog(
            onDismiss = { showLogoutDialog = false },
            onConfirm = {
                showLogoutDialog = false
                ErrorUtils.safeUiAction(context, "Çıkış yapılamadı") { viewModel.logout() }
            }
        )
    }

    if (showExitDialog) {
        ExitConfirmDialog(
            onDismiss = { showExitDialog = false },
            onConfirmExit = {
                showExitDialog = false
                (context as? Activity)?.finish()
            }
        )
    }

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (selectedTab) {
                            0 -> "Bildirimler"
                            1 -> "Çağrı Geçmişi"
                            2 -> "Garsonlar"
                            else -> "Personel"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg),
                actions = {
                    IconButton(
                        onClick = {
                            ErrorUtils.safeUiAction(context) {
                                showAnnouncementsScreen = true
                            }
                        },
                        modifier = Modifier.testTag("manager_announcement_button")
                    ) {
                        AnnouncementsBellIcon(
                            unreadCount = unreadManagementCount,
                            badgeColor = StatusAmber,
                            badgeContentColor = DarkBg,
                            badgeTag = "manager_announcements_badge"
                        )
                    }
                    if (com.example.utils.FeatureFlags.ORDERS_ENABLED) {
                        IconButton(
                            onClick = { ErrorUtils.safeUiAction(context) { showBoardScreen = true } },
                            modifier = Modifier.testTag("manager_board_button")
                        ) {
                            Icon(Icons.Default.Dashboard, contentDescription = "Pano", tint = TextSecondary)
                        }
                    }
                    if (com.example.utils.FeatureFlags.ORDERS_ENABLED) {
                        IconButton(
                            onClick = { ErrorUtils.safeUiAction(context) { showStationsScreen = true } },
                            modifier = Modifier.testTag("manager_stations_button")
                        ) {
                            Icon(Icons.Default.Kitchen, contentDescription = "İstasyonlar", tint = TextSecondary)
                        }
                    }
                    if (com.example.utils.FeatureFlags.ORDERS_ENABLED) {
                        IconButton(
                            onClick = { ErrorUtils.safeUiAction(context) { showMenuScreen = true } },
                            modifier = Modifier.testTag("manager_menu_button")
                        ) {
                            Icon(Icons.Default.RestaurantMenu, contentDescription = "Menü", tint = TextSecondary)
                        }
                    }
                    IconButton(
                        onClick = {
                            ErrorUtils.safeUiAction(context) {
                                showSettings = true
                            }
                        },
                        modifier = Modifier.testTag("settings_button")
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = "Ayarlar", tint = TextSecondary)
                    }
                    IconButton(
                        onClick = {
                            ErrorUtils.safeUiAction(context) {
                                showLocationDialog = true
                            }
                        },
                        modifier = Modifier.testTag("manager_location_button")
                    ) {
                        Icon(Icons.Default.LocationOn, contentDescription = "Şube Konumu", tint = TextSecondary)
                    }
                    IconButton(
                        onClick = { showLogoutDialog = true },
                        modifier = Modifier.testTag("logout_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Çıkış Yap", tint = TextSecondary)
                    }
                }
            )
        },
        bottomBar = {
            val tabs = listOf(
                Triple(0, "Bildirimler", Icons.Default.Notifications),
                Triple(1, "Geçmiş", Icons.Default.History),
                Triple(2, "Garsonlar", Icons.Default.People),
                Triple(3, "Personel", Icons.Default.Badge)
            )
            CappedNavFontScale(tabs.map { it.second }) { labelsOnlySelected ->
                NavigationBar(
                    containerColor = DarkSurface,
                    modifier = Modifier.testTag("bottom_nav")
                ) {

                    tabs.forEach { (index, label, icon) ->
                        val isSelected = selectedTab == index
                        NavigationBarItem(
                            selected = isSelected,
                            onClick = {
                                ErrorUtils.safeUiAction(context) {
                                    selectedTab = index
                                }
                            },
                            icon = {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .width(20.dp)
                                                .height(2.dp)
                                                .background(BrandGold, RoundedCornerShape(1.dp))
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(2.dp))
                                    }
                                    Icon(icon, contentDescription = label)
                                }
                            },
                            label = { NavLabel(label, Modifier.testTag("manager_nav_label_$index")) },
                            alwaysShowLabel = !labelsOnlySelected,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = BrandOffWhite,
                                selectedTextColor = BrandOffWhite,
                                indicatorColor = BrandGold.copy(alpha = 0.28f),
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary
                            ),
                            modifier = when (index) {
                                1 -> Modifier.testTag("history_nav_item")
                                3 -> Modifier.testTag("personel_nav_item")
                                else -> Modifier
                            }
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(DarkBg)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (unreadManagementCount > 0 && selectedTab == 0) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clickable { showAnnouncementsScreen = true }
                            .testTag("manager_unread_announcement_banner"),
                        color = BrandSecondaryForest,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Campaign, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Yönetimden $unreadManagementCount yeni duyurunuz var",
                                    color = BrandOffWhite,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            Text("Görüntüle →", color = BrandGoldLight, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (selectedTab) {
                        0 -> NotificationsTab(viewModel)
                        1 -> CallHistoryTab(viewModel)
                        2 -> WaitersTab(viewModel)
                        else -> PersonelTab(viewModel)
                    }
                }
            }

            if (showLocationDialog) {
                SetBranchLocationDialog(
                    viewModel = viewModel,
                    branchId = userBranchId,
                    onDismiss = { showLocationDialog = false }
                )
            }

            if (showAnnouncementDialog) {
                SendAnnouncementDialog(
                    viewModel = viewModel,
                    branchId = userBranchId,
                    onDismiss = { showAnnouncementDialog = false }
                )
            }

            // Real-time top/bottom approval bar overlay
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(10f)
            ) {
                LiveApprovalBanner(
                    info = approvedCallInfo,
                    onDismiss = { viewModel.clearApprovedCallEvent() }
                )
            }
        }
    }
}
