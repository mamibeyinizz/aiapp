package com.example.ui

import com.example.viewmodel.WORDPRESS_BASE_URL
import com.example.utils.FormatUtils
import com.example.utils.ShiftDateTimeUtils

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.LocationUtils
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.ApprovedCallInfo
import com.example.viewmodel.AppViewModel
import com.example.viewmodel.LoginState
import com.google.firebase.Timestamp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
                        fontWeight = FontWeight.Bold,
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
                        BadgedBox(
                            badge = {
                                if (unreadManagementCount > 0) {
                                    Badge(
                                        containerColor = StatusAmber,
                                        contentColor = DarkBg,
                                        modifier = Modifier.testTag("manager_announcements_badge")
                                    ) {
                                        Text(
                                            text = "$unreadManagementCount",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.Campaign, contentDescription = "Duyurular", tint = BrandGoldLight)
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
                        onClick = {
                            ErrorUtils.safeUiAction(context, "Çıkış yapılamadı") {
                                viewModel.logout()
                            }
                        },
                        modifier = Modifier.testTag("logout_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Çıkış Yap", tint = TextSecondary)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = DarkSurface,
                modifier = Modifier.testTag("bottom_nav")
            ) {
                val tabs = listOf(
                    Triple(0, "Bildirimler", Icons.Default.Notifications),
                    Triple(1, "Geçmiş", Icons.Default.History),
                    Triple(2, "Garsonlar", Icons.Default.People),
                    Triple(3, "Personel", Icons.Default.Badge)
                )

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
                        label = { Text(label, fontSize = 12.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = BrandOffWhite,
                            selectedTextColor = BrandOffWhite,
                            indicatorColor = Color.Transparent,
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
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text("Görüntüle →", color = BrandGoldLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
