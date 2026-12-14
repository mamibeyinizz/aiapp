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

// --- WAITER ANNOUNCEMENTS SCREEN (Profilim -> Duyurular) ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaiterAnnouncementsScreen(
    viewModel: AppViewModel,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val announcements by viewModel.announcements.collectAsStateWithLifecycle()
    val currentUserId = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    var selectedSourceTab by remember { mutableIntStateOf(0) } // 0: YÖNETİM, 1: MÜDÜR
    var filterType by remember { mutableIntStateOf(0) } // 0: Tümü, 1: Okunmamış

    LaunchedEffect(Unit) {
        viewModel.startAnnouncementsListener()
    }

    // Unread count for YÖNETİM (Admin / Sistem)
    val unreadManagementCount = remember(announcements, currentUserId) {
        announcements.count { a ->
            val isForMe = a.targetType == "all_staff" || a.targetType == "all" || a.targetType == "branch" || a.targetUserUid == currentUserId || a.targetUserId == currentUserId
            isForMe && a.isManagement() && !a.readUids.contains(currentUserId)
        }
    }

    // Unread count for MÜDÜR
    val unreadManagerCount = remember(announcements, currentUserId) {
        announcements.count { a ->
            val isForMe = a.targetType == "all_staff" || a.targetType == "all" || a.targetType == "branch" || a.targetUserUid == currentUserId || a.targetUserId == currentUserId
            isForMe && a.isManager() && !a.readUids.contains(currentUserId)
        }
    }

    // Base announcements filtered for active source tab
    val sourceList = remember(announcements, currentUserId, selectedSourceTab) {
        announcements.filter { a ->
            val isForMe = a.targetType == "all_staff" || a.targetType == "all" || a.targetType == "branch" || a.targetUserUid == currentUserId || a.targetUserId == currentUserId
            if (!isForMe) return@filter false
            if (selectedSourceTab == 0) a.isManagement() else a.isManager()
        }
    }

    // Final list based on Tümü / Okunmamış subfilter
    val filteredList = remember(sourceList, currentUserId, filterType) {
        if (filterType == 1) {
            sourceList.filter { !it.readUids.contains(currentUserId) }
        } else {
            sourceList
        }
    }

    val currentTabUnreadCount = if (selectedSourceTab == 0) unreadManagementCount else unreadManagerCount

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("Duyurular", fontWeight = FontWeight.Bold, color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBackClick, modifier = Modifier.testTag("announcements_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextSecondary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            // --- TOP SOURCE TABS: YÖNETİM & MÜDÜR ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DarkSurface)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Tab 0: YÖNETİM
                val isMgmtSelected = selectedSourceTab == 0
                val mgmtTitle = if (unreadManagementCount > 0) "Yönetim ($unreadManagementCount)" else "Yönetim"
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { selectedSourceTab = 0 }
                        .testTag("tab_announcements_management"),
                    color = if (isMgmtSelected) BrandGreenHover else Color.Transparent,
                    border = if (isMgmtSelected) BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f)) else null,
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AdminPanelSettings,
                            contentDescription = null,
                            tint = if (isMgmtSelected) BrandGoldLight else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = mgmtTitle,
                            color = if (isMgmtSelected) BrandOffWhite else TextSecondary,
                            fontWeight = if (isMgmtSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 14.sp
                        )
                    }
                }

                // Tab 1: MÜDÜR
                val isMgrSelected = selectedSourceTab == 1
                val mgrTitle = if (unreadManagerCount > 0) "Müdür ($unreadManagerCount)" else "Müdür"
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { selectedSourceTab = 1 }
                        .testTag("tab_announcements_manager"),
                    color = if (isMgrSelected) BrandGreenHover else Color.Transparent,
                    border = if (isMgrSelected) BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f)) else null,
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SupervisorAccount,
                            contentDescription = null,
                            tint = if (isMgrSelected) BrandGoldLight else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = mgrTitle,
                            color = if (isMgrSelected) BrandOffWhite else TextSecondary,
                            fontWeight = if (isMgrSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Sub-filter row: Tümü / Okunmamış for the currently active source
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterTabButton(
                    title = "Tümü (${sourceList.size})",
                    isSelected = filterType == 0,
                    onClick = { filterType = 0 },
                    testTag = "filter_tab_all_announcements"
                )
                FilterTabButton(
                    title = "Okunmamış ($currentTabUnreadCount)",
                    isSelected = filterType == 1,
                    onClick = { filterType = 1 },
                    testTag = "filter_tab_unread_announcements"
                )
            }

            if (filteredList.isEmpty()) {
                val emptyMessage = when {
                    filterType == 1 && selectedSourceTab == 0 -> "Okunmamış yönetim duyurunuz yok"
                    filterType == 1 && selectedSourceTab == 1 -> "Okunmamış müdür duyurunuz yok"
                    selectedSourceTab == 0 -> "Henüz yönetim duyurusu yok"
                    else -> "Henüz müdür duyurusu yok"
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (selectedSourceTab == 0) Icons.Default.AdminPanelSettings else Icons.Default.SupervisorAccount,
                            contentDescription = null,
                            tint = TextSecondary.copy(alpha = 0.35f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = emptyMessage,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(filteredList, key = { it.id }) { item ->
                        val isRead = item.readUids.contains(currentUserId)
                        val isPersonal = item.targetType == "user"
                        val isManagementItem = item.isManagement()
                        val dateStr = remember(item.createdAt) {
                            item.createdAt?.toDate()?.let {
                                java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.forLanguageTag("tr")).format(it)
                            } ?: ""
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!isRead) {
                                        viewModel.markAnnouncementAsRead(item.id)
                                    }
                                }
                                .testTag("announcement_card_${item.id}"),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isRead) DarkSurface else BrandSecondaryForest
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isRead) BorderColor else StatusAmber.copy(alpha = 0.35f)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        // Source Tag
                                        Surface(
                                            color = if (isManagementItem) BrandGold.copy(alpha = 0.15f) else BrandGreenHover,
                                            shape = RoundedCornerShape(4.dp),
                                            border = BorderStroke(1.dp, if (isManagementItem) BrandGold.copy(alpha = 0.45f) else BorderColor)
                                        ) {
                                            Text(
                                                text = if (isManagementItem) "Yönetim" else "Müdür",
                                                color = if (isManagementItem) BrandGoldLight else BrandOffWhite,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }

                                        Text(
                                            text = item.title,
                                            color = BrandOffWhite,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (!isRead) {
                                        Surface(
                                            color = StatusAmber.copy(alpha = 0.15f),
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.35f)),
                                            modifier = Modifier.clickable {
                                                viewModel.markAnnouncementAsRead(item.id)
                                            }.testTag("mark_read_button_${item.id}")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .background(StatusAmber, CircleShape)
                                                )
                                                Text(
                                                    text = "Yeni",
                                                    color = StatusAmber,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = "✓ Okundu",
                                            color = TextSecondary.copy(alpha = 0.7f),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Normal
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = item.message,
                                    color = BrandOffWhite.copy(alpha = 0.9f),
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${item.senderName.ifEmpty { if (isManagementItem) "Yönetim (Admin)" else "Şube Müdürü" }} · $dateStr",
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )

                                    if (isPersonal) {
                                        Surface(
                                            color = BrandGreenHover,
                                            shape = RoundedCornerShape(4.dp),
                                            border = BorderStroke(1.dp, BorderColor)
                                        ) {
                                            Text(
                                                text = "Size Özel",
                                                color = BrandTextMuted,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- 5.3.1 MANAGER ANNOUNCEMENTS SCREEN (Yönetim & Müdür Duyuruları) ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManagerAnnouncementsScreen(
    viewModel: AppViewModel,
    onBackClick: () -> Unit,
    onSendNewAnnouncement: () -> Unit,
    modifier: Modifier = Modifier
) {
    val announcements by viewModel.announcements.collectAsStateWithLifecycle()
    val userBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val currentUserId = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    var selectedSourceTab by remember { mutableIntStateOf(0) } // 0: YÖNETİM, 1: MÜDÜR
    var filterType by remember { mutableIntStateOf(0) } // 0: Tümü, 1: Okunmamış

    LaunchedEffect(Unit) {
        viewModel.startAnnouncementsListener()
    }

    // Helper for matching management announcements meant for this manager
    val isForManager = remember(currentUserId, userBranchId) {
        { a: Announcement ->
            val targetMatch = a.targetType == "all_staff" ||
                    a.targetType == "all" ||
                    (a.targetType == "branch" && (a.branchId == userBranchId || a.targetBranchId == userBranchId || a.branchId == "all")) ||
                    a.targetUserUid == currentUserId ||
                    a.targetUserId == currentUserId
            targetMatch && a.isManagement()
        }
    }

    // Unread count for YÖNETİM (Admin / Sistem)
    val unreadManagementCount = remember(announcements, currentUserId, userBranchId) {
        announcements.count { isForManager(it) && !it.readUids.contains(currentUserId) }
    }

    // Management announcements
    val managementList = remember(announcements, currentUserId, userBranchId) {
        announcements.filter { isForManager(it) }
    }

    // Filtered Management list (Tümü / Okunmamış)
    val filteredManagementList = remember(managementList, currentUserId, filterType) {
        if (filterType == 1) {
            managementList.filter { !it.readUids.contains(currentUserId) }
        } else {
            managementList
        }
    }

    // Manager's own sent announcements and branch manager announcements
    val managerSentList = remember(announcements, currentUserId, userBranchId) {
        announcements.filter {
            it.senderUid == currentUserId ||
            (it.isManager() && (it.branchId == userBranchId || it.targetBranchId == userBranchId))
        }
    }

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("Duyurular", fontWeight = FontWeight.Bold, color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBackClick, modifier = Modifier.testTag("manager_announcements_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextSecondary)
                    }
                },
                actions = {
                    IconButton(
                        onClick = onSendNewAnnouncement,
                        modifier = Modifier.testTag("manager_announcements_top_send_button")
                    ) {
                        Icon(Icons.Default.Campaign, contentDescription = "Duyuru Gönder", tint = BrandGoldLight)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onSendNewAnnouncement,
                containerColor = BrandGreenHover,
                contentColor = BrandOffWhite,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .border(1.dp, BrandGold.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .testTag("manager_new_announcement_fab")
            ) {
                Icon(Icons.Default.Campaign, contentDescription = null, tint = BrandGoldLight)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Yeni Duyuru Gönder", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            // --- TOP SOURCE TABS: YÖNETİM & MÜDÜR ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DarkSurface)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Tab 0: YÖNETİM
                val isMgmtSelected = selectedSourceTab == 0
                val mgmtTitle = if (unreadManagementCount > 0) "Yönetim ($unreadManagementCount)" else "Yönetim"
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { selectedSourceTab = 0 }
                        .testTag("tab_announcements_management"),
                    color = if (isMgmtSelected) BrandGreenHover else Color.Transparent,
                    border = if (isMgmtSelected) BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f)) else null,
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AdminPanelSettings,
                            contentDescription = null,
                            tint = if (isMgmtSelected) BrandGoldLight else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = mgmtTitle,
                            color = if (isMgmtSelected) BrandOffWhite else TextSecondary,
                            fontWeight = if (isMgmtSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 14.sp
                        )
                    }
                }

                // Tab 1: MÜDÜR
                val isMgrSelected = selectedSourceTab == 1
                val mgrTitle = "Müdür"
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { selectedSourceTab = 1 }
                        .testTag("tab_announcements_manager"),
                    color = if (isMgrSelected) BrandGreenHover else Color.Transparent,
                    border = if (isMgrSelected) BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f)) else null,
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SupervisorAccount,
                            contentDescription = null,
                            tint = if (isMgrSelected) BrandGoldLight else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = mgrTitle,
                            color = if (isMgrSelected) BrandOffWhite else TextSecondary,
                            fontWeight = if (isMgrSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Sub-filter row
            if (selectedSourceTab == 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterTabButton(
                        title = "Tümü (${managementList.size})",
                        isSelected = filterType == 0,
                        onClick = { filterType = 0 },
                        testTag = "filter_tab_all_management"
                    )
                    FilterTabButton(
                        title = "Okunmamış ($unreadManagementCount)",
                        isSelected = filterType == 1,
                        onClick = { filterType = 1 },
                        testTag = "filter_tab_unread_management"
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterTabButton(
                        title = "Gönderilenler (${managerSentList.size})",
                        isSelected = true,
                        onClick = {},
                        testTag = "filter_tab_all_manager_sent"
                    )
                }
            }

            // List or Empty State
            if (selectedSourceTab == 0) {
                if (filteredManagementList.isEmpty()) {
                    val emptyMsg = if (filterType == 1) "Okunmamış yönetim duyurunuz yok" else "Henüz yönetim duyurusu yok"
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.AdminPanelSettings,
                                contentDescription = null,
                                tint = TextSecondary.copy(alpha = 0.35f),
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = emptyMsg,
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 80.dp)
                    ) {
                        items(filteredManagementList, key = { it.id }) { item ->
                            val isRead = item.readUids.contains(currentUserId)
                            val isPersonal = item.targetType == "user"
                            val dateStr = remember(item.createdAt) {
                                item.createdAt?.toDate()?.let {
                                    java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.forLanguageTag("tr")).format(it)
                                } ?: ""
                            }

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (!isRead) {
                                            viewModel.markAnnouncementAsRead(item.id)
                                        }
                                    }
                                    .testTag("announcement_card_${item.id}"),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isRead) DarkSurface else BrandSecondaryForest
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (isRead) BorderColor else StatusAmber.copy(alpha = 0.35f)
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Surface(
                                                color = BrandGold.copy(alpha = 0.15f),
                                                shape = RoundedCornerShape(4.dp),
                                                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.45f))
                                            ) {
                                                Text(
                                                    text = "Yönetim",
                                                    color = BrandGoldLight,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }

                                            Text(
                                                text = item.title,
                                                color = BrandOffWhite,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (!isRead) {
                                            Surface(
                                                color = StatusAmber.copy(alpha = 0.15f),
                                                shape = RoundedCornerShape(6.dp),
                                                border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.35f)),
                                                modifier = Modifier.clickable {
                                                    viewModel.markAnnouncementAsRead(item.id)
                                                }.testTag("mark_read_button_${item.id}")
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .background(StatusAmber, CircleShape)
                                                    )
                                                    Text(
                                                        text = "Yeni",
                                                        color = StatusAmber,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        } else {
                                            Text(
                                                text = "✓ Okundu",
                                                color = TextSecondary.copy(alpha = 0.7f),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Normal
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Text(
                                        text = item.message,
                                        color = BrandOffWhite.copy(alpha = 0.9f),
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${item.senderName.ifEmpty { "Yönetim (Admin)" }} · $dateStr",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )

                                        if (isPersonal) {
                                            Surface(
                                                color = BrandGreenHover,
                                                shape = RoundedCornerShape(4.dp),
                                                border = BorderStroke(1.dp, BorderColor)
                                            ) {
                                                Text(
                                                    text = "Müdüre Özel",
                                                    color = BrandTextMuted,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Tab 1: MÜDÜR (Gönderdiklerim)
                if (managerSentList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.SupervisorAccount,
                                contentDescription = null,
                                tint = TextSecondary.copy(alpha = 0.35f),
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Henüz müdür duyurusu yok",
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Personelinize duyuru göndermek için alttaki butonu kullanın",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 80.dp)
                    ) {
                        items(managerSentList, key = { it.id }) { item ->
                            val isPersonal = item.targetType == "user"
                            val dateStr = remember(item.createdAt) {
                                item.createdAt?.toDate()?.let {
                                    java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.forLanguageTag("tr")).format(it)
                                } ?: ""
                            }
                            val targetDesc = if (isPersonal) {
                                "Personel: ${item.targetUserName.ifEmpty { "Seçili Personel" }}"
                            } else {
                                "Tüm Personelim"
                            }

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("manager_sent_card_${item.id}"),
                                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                border = BorderStroke(1.dp, BorderColor),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Surface(
                                                color = BrandGreenHover,
                                                shape = RoundedCornerShape(4.dp),
                                                border = BorderStroke(1.dp, BorderColor)
                                            ) {
                                                Text(
                                                    text = "Müdür",
                                                    color = BrandOffWhite,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }

                                            Text(
                                                text = item.title,
                                                color = BrandOffWhite,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Surface(
                                            color = BrandGreenHover.copy(alpha = 0.5f),
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(1.dp, BorderColor.copy(alpha = 0.5f))
                                        ) {
                                            Text(
                                                text = targetDesc,
                                                color = BrandGoldLight,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Text(
                                        text = item.message,
                                        color = BrandOffWhite.copy(alpha = 0.9f),
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${item.senderName.ifEmpty { "Şube Müdürü" }} · $dateStr",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )

                                        Text(
                                            text = if (item.readUids.isEmpty()) "Henüz okunmadı" else "✓ ${item.readUids.size} personel okudu",
                                            color = if (item.readUids.isEmpty()) TextSecondary else StatusGreen,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- ANNOUNCEMENT SEND DIALOG (Admin & Manager) ---
@Composable
fun SendAnnouncementDialog(
    viewModel: AppViewModel,
    branchId: String = "",
    onDismiss: () -> Unit
) {
    val waiters by viewModel.waiters.collectAsStateWithLifecycle()
    val branches by viewModel.branches.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val currentUserRole by viewModel.userRole.collectAsStateWithLifecycle()
    val currentUserBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val currentAuthEmail = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email?.lowercase() ?: "" }
    val isAdmin = currentUserRole in listOf("admin", "yonetici", "yönetici", "administrator", "sistem", "kurucu", "patron") ||
            currentAuthEmail == "admin@qrservis.local" ||
            currentAuthEmail == "muhammedulusoyresmi@gmail.com" ||
            currentAuthEmail.contains("admin") ||
            currentAuthEmail.contains("yonetici") ||
            (currentUserRole.isEmpty() && currentUserBranchId.isEmpty())
    val isManager = !isAdmin && (currentUserRole in listOf("mudur", "müdür", "manager") || currentUserBranchId.isNotEmpty())

    // Target Scope:
    // Admin: "all_staff" (Tüm Şubelerdeki Personel), "branch" (Belirli Şube - Tüm Garsonlar), "user" (Belirli Personel)
    // Manager: "branch" (Kendi Şubesindeki Tüm Personel), "user" (Belirli Personel)
    var targetScope by remember {
        mutableStateOf(
            if (isAdmin) {
                if (branchId.isNotEmpty() && branchId != "all") "branch" else "all_staff"
            } else {
                "branch"
            }
        )
    }

    var selectedBranchId by remember(branchId, branches) {
        mutableStateOf(
            if (branchId.isNotEmpty() && branchId != "all") branchId
            else if (isManager) currentUserBranchId
            else branches.firstOrNull()?.id ?: ""
        )
    }

    var selectedPersonnelUid by remember { mutableStateOf("") }
    var selectedPersonnelName by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var showConfirmDialog by remember { mutableStateOf(false) }
    var sendErrorMessage by remember { mutableStateOf<String?>(null) }

    val selectedBranch = remember(branches, selectedBranchId, currentUserBranchId, isManager) {
        if (isManager) {
            branches.find { it.id == currentUserBranchId }
        } else {
            branches.find { it.id == selectedBranchId }
        }
    }

    // Candidate personnel for specific user targeting:
    // Manager can ONLY see waiters and personnel belonging to their own branch
    val candidateUsers = remember(isAdmin, allUsers, waiters, selectedBranchId, targetScope, currentUserBranchId) {
        if (isAdmin) {
            allUsers.filter { user ->
                user.rol != "admin" && (selectedBranchId.isEmpty() || selectedBranchId == "all" || user.branchId == selectedBranchId)
            }
        } else {
            waiters.filter { it.rol != "admin" && (currentUserBranchId.isEmpty() || it.branchId == currentUserBranchId) }
        }
    }

    // Explicit Target Summary (Matches exact format: "Tüm Personel" | "Şube: X" | "Personel: X")
    val targetSummaryText = remember(targetScope, isAdmin, selectedBranch, selectedPersonnelName, selectedBranchId) {
        when {
            isAdmin && targetScope == "all_staff" -> "Tüm Personel"
            isAdmin && targetScope == "branch" -> {
                val bName = selectedBranch?.ad ?: "Seçili Şube"
                "Şube: $bName"
            }
            !isAdmin && (targetScope == "all" || targetScope == "branch") -> {
                val bName = selectedBranch?.ad ?: "Şubem"
                "Tüm Personelim ($bName)"
            }
            targetScope == "user" -> {
                if (selectedPersonnelName.isNotEmpty()) {
                    "Personel: $selectedPersonnelName"
                } else {
                    "Personel: (Seçilmedi)"
                }
            }
            else -> "Tüm Personel"
        }
    }

    val finalTargetType = when {
        isAdmin && targetScope == "all_staff" -> "all_staff"
        isAdmin && targetScope == "branch" -> "branch"
        targetScope == "user" -> "user"
        else -> "branch" // Manager's own branch staff
    }

    val finalBranchId = when {
        isAdmin && targetScope == "all_staff" -> "all"
        isAdmin && targetScope == "branch" -> selectedBranchId
        isAdmin && targetScope == "user" -> {
            val userBranch = candidateUsers.find { it.uid == selectedPersonnelUid }?.branchId ?: ""
            if (userBranch.isNotEmpty()) userBranch else selectedBranchId
        }
        else -> currentUserBranchId
    }

    val finalBranchName = when {
        isAdmin && targetScope == "all_staff" -> "Tüm Şubeler"
        selectedBranch != null -> selectedBranch.ad
        else -> ""
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            containerColor = DarkSurface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Campaign, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Duyuru Gönderilsin mi?", color = TextPrimary, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Hedef:",
                        color = BrandGoldLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = targetSummaryText,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(color = BorderColor.copy(alpha = 0.3f), thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Başlık: $title", color = BrandGoldLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(message, color = TextSecondary, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        isSending = true
                        sendErrorMessage = null
                        viewModel.sendAnnouncement(
                            branchId = finalBranchId,
                            branchName = finalBranchName,
                            title = title,
                            message = message,
                            targetType = finalTargetType,
                            targetBranchId = finalBranchId,
                            targetBranchName = finalBranchName,
                            targetUserUid = if (targetScope == "user") selectedPersonnelUid else "",
                            targetUserName = if (targetScope == "user") selectedPersonnelName else "",
                            onSuccess = { statusMsg ->
                                isSending = false
                                Toast.makeText(context, statusMsg, Toast.LENGTH_LONG).show()
                                onDismiss()
                            },
                            onError = { err ->
                                isSending = false
                                sendErrorMessage = err
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("confirm_send_announcement_button")
                ) {
                    Text("Onayla ve Gönder", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text("Geri", color = TextSecondary)
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.70f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            val isNarrow = maxWidth < 350.dp
            val horizontalPadding = if (isNarrow) 12.dp else 16.dp

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.96f)
                    .widthIn(max = 680.dp),
                color = DarkSurface,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                border = BorderStroke(1.dp, BorderColor.copy(alpha = 0.6f))
            ) {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    containerColor = DarkSurface,
                    topBar = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(DarkSurface)
                                .padding(top = 10.dp)
                        ) {
                            // Sheet Drag Handle
                            Box(
                                modifier = Modifier
                                    .size(width = 44.dp, height = 4.dp)
                                    .background(BorderColor, RoundedCornerShape(2.dp))
                                    .align(Alignment.CenterHorizontally)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(BrandGreenHover, CircleShape)
                                            .border(1.dp, BrandGold.copy(alpha = 0.5f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Campaign,
                                            contentDescription = null,
                                            tint = BrandGoldLight,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Yeni Duyuru Gönder",
                                            color = TextPrimary,
                                            fontSize = if (isNarrow) 16.sp else 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (isAdmin) "Personel veya şubeye anlık bildirim" else "Şubenizdeki personellere anlık bildirim",
                                            color = TextSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("cancel_announcement_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Kapat",
                                        tint = TextSecondary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = BorderColor.copy(alpha = 0.4f), thickness = 1.dp)
                        }
                    },
                    bottomBar = {
                        // Fixed bottom bar that sits right above keyboard when IME is open
                        Surface(
                            color = DarkSurface,
                            border = BorderStroke(1.dp, BorderColor.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                                    border = BorderStroke(1.dp, BorderColor),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Vazgeç", fontSize = 13.5.sp)
                                }

                                Button(
                                    onClick = {
                                        sendErrorMessage = null
                                        if (targetScope == "user" && selectedPersonnelUid.isEmpty()) {
                                            Toast.makeText(context, "Lütfen bir personel seçin", Toast.LENGTH_SHORT).show()
                                            return@Button
                                        }
                                        if (isAdmin && targetScope == "branch" && selectedBranchId.isEmpty()) {
                                            Toast.makeText(context, "Lütfen bir şube seçin", Toast.LENGTH_SHORT).show()
                                            return@Button
                                        }
                                        if (title.isBlank() || message.isBlank()) {
                                            Toast.makeText(context, "Başlık ve mesaj boş olamaz", Toast.LENGTH_SHORT).show()
                                            return@Button
                                        }
                                        showConfirmDialog = true
                                    },
                                    enabled = !isSending,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = BrandGreenHover,
                                        contentColor = BrandOffWhite,
                                        disabledContainerColor = DarkBg,
                                        disabledContentColor = TextSecondary
                                    ),
                                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("send_announcement_submit_button")
                                ) {
                                    if (isSending) {
                                        CircularProgressIndicator(
                                            color = BrandGold,
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Campaign,
                                            contentDescription = null,
                                            tint = BrandGoldLight,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Duyuruyu Gönder",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = if (isNarrow) 13.5.sp else 14.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = horizontalPadding, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (sendErrorMessage != null) {
                            Surface(
                                color = StatusRed.copy(alpha = 0.15f),
                                border = BorderStroke(1.dp, StatusRed.copy(alpha = 0.6f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = StatusRed,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = sendErrorMessage ?: "",
                                        color = TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // 1. Hedef Seçimi (Tüm / Şube / Personel)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Hedef Seçimi",
                                    color = TextSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = when {
                                        targetScope == "user" -> "Belirli bir personel hedefleniyor"
                                        targetScope == "branch" -> "Seçili şubedeki personeller hedefleniyor"
                                        isAdmin -> "Tüm şubelerdeki kayıtlı personeller hedefleniyor"
                                        else -> "Şubenizdeki tüm personeller hedefleniyor"
                                    },
                                    color = BrandGoldLight,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            if (isAdmin) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TargetScopeButton(
                                        title = "Tüm",
                                        icon = Icons.Default.People,
                                        isSelected = targetScope == "all_staff",
                                        onClick = {
                                            targetScope = "all_staff"
                                            selectedPersonnelUid = ""
                                            selectedPersonnelName = ""
                                        },
                                        testTag = "target_all_staff_button",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TargetScopeButton(
                                        title = "Şube",
                                        icon = Icons.Default.Storefront,
                                        isSelected = targetScope == "branch",
                                        onClick = {
                                            targetScope = "branch"
                                            selectedPersonnelUid = ""
                                            selectedPersonnelName = ""
                                        },
                                        testTag = "target_branch_button",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TargetScopeButton(
                                        title = "Personel",
                                        icon = Icons.Default.Person,
                                        isSelected = targetScope == "user",
                                        onClick = { targetScope = "user" },
                                        testTag = "target_user_button",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TargetScopeButton(
                                        title = "Tüm Personelim",
                                        icon = Icons.Default.People,
                                        isSelected = targetScope == "all" || targetScope == "branch",
                                        onClick = {
                                            targetScope = "branch"
                                            selectedPersonnelUid = ""
                                            selectedPersonnelName = ""
                                        },
                                        testTag = "target_all_button",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TargetScopeButton(
                                        title = "Belirli Personel",
                                        icon = Icons.Default.Person,
                                        isSelected = targetScope == "user",
                                        onClick = { targetScope = "user" },
                                        testTag = "target_user_button",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // 2. Şube Seçimi (Eğer Admin ve Şube veya Personel seçilmişse)
                        if (isAdmin && (targetScope == "branch" || targetScope == "user")) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (targetScope == "branch") "Duyuru İletilecek Şube:" else "Personel Listesini Filtrele (Şube):",
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (branches.isEmpty()) {
                                    Text("Kayıtlı şube bulunamadı.", color = StatusRed, fontSize = 12.sp)
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (targetScope == "user") {
                                            val isAllSelected = selectedBranchId.isEmpty() || selectedBranchId == "all"
                                            Surface(
                                                modifier = Modifier
                                                    .clickable {
                                                        selectedBranchId = "all"
                                                    },
                                                color = if (isAllSelected) BrandGreenHover else DarkBg,
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, if (isAllSelected) BrandGold else BorderColor)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.People,
                                                        contentDescription = null,
                                                        tint = if (isAllSelected) BrandGoldLight else TextSecondary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "Tüm Şubeler",
                                                        color = if (isAllSelected) BrandOffWhite else TextSecondary,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = if (isAllSelected) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                }
                                            }
                                        }

                                        branches.forEach { b ->
                                            val isSelected = selectedBranchId == b.id
                                            Surface(
                                                modifier = Modifier
                                                    .clickable {
                                                        selectedBranchId = b.id
                                                        if (targetScope == "branch") {
                                                            selectedPersonnelUid = ""
                                                            selectedPersonnelName = ""
                                                        }
                                                    }
                                                    .testTag("branch_chip_${b.id}"),
                                                color = if (isSelected) BrandGreenHover else DarkBg,
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, if (isSelected) BrandGold else BorderColor)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Storefront,
                                                        contentDescription = null,
                                                        tint = if (isSelected) BrandGoldLight else TextSecondary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = b.ad,
                                                        color = if (isSelected) BrandOffWhite else TextSecondary,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Personel Seçimi (Eğer Personel seçilmişse)
                        if (targetScope == "user") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Personel Seçin:",
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (candidateUsers.isEmpty()) {
                                    Text("Bu kapsamda kayıtlı personel bulunamadı.", color = StatusRed, fontSize = 12.sp)
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 200.dp)
                                            .background(DarkBg, RoundedCornerShape(10.dp))
                                            .border(1.dp, BorderColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                            .padding(6.dp)
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        candidateUsers.forEach { u ->
                                            val isSelected = selectedPersonnelUid == u.uid
                                            val branchLabel = if (isAdmin) {
                                                val bName = branches.find { it.id == u.branchId }?.ad ?: ""
                                                if (bName.isNotEmpty()) " · $bName" else ""
                                            } else ""

                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        selectedPersonnelUid = u.uid
                                                        selectedPersonnelName = u.ad.ifEmpty { u.kullaniciAdi }
                                                    }
                                                    .testTag("personnel_item_${u.uid}"),
                                                color = if (isSelected) BrandGreenHover else DarkBg,
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, if (isSelected) BrandGold.copy(alpha = 0.6f) else BorderColor.copy(alpha = 0.3f))
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = Icons.Default.Person,
                                                            contentDescription = null,
                                                            tint = if (isSelected) BrandGoldLight else TextSecondary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text(
                                                            text = "${u.ad.ifEmpty { u.kullaniciAdi }}$branchLabel",
                                                            color = if (isSelected) BrandOffWhite else TextPrimary,
                                                            fontSize = 13.sp,
                                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                                        )
                                                    }
                                                    if (isSelected) {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = BrandGoldLight,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 4. Seçilen Hedef Göstergesi (Net ve dikkat çekici)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("target_summary_box"),
                            color = DarkBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(BrandGreenHover.copy(alpha = 0.7f), CircleShape)
                                        .border(1.dp, BrandGold.copy(alpha = 0.4f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = when (targetScope) {
                                            "branch" -> Icons.Default.Storefront
                                            "user" -> Icons.Default.Person
                                            else -> Icons.Default.Campaign
                                        },
                                        contentDescription = null,
                                        tint = BrandGoldLight,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "SEÇİLEN HEDEF",
                                        color = BrandGoldLight,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.5.sp
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = targetSummaryText,
                                        color = BrandOffWhite,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = when {
                                            targetScope == "user" && selectedPersonnelName.isEmpty() -> "Lütfen yukarıdaki listeden bir personel seçiniz"
                                            isAdmin && targetScope == "all_staff" -> "Tüm şubelerdeki personellere anlık iletilecektir"
                                            targetScope == "branch" -> "Seçilen şubedeki personellere anlık iletilecektir"
                                            targetScope == "user" -> "Yalnızca bu personele anlık bildirim iletilecektir"
                                            else -> "Şubenizdeki tüm personellere anlık iletilecektir"
                                        },
                                        color = if (targetScope == "user" && selectedPersonnelName.isEmpty()) StatusAmber else TextSecondary,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // 5. Başlık Alanı (Daha büyük ve ferah)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Duyuru Başlığı",
                                color = TextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it },
                                placeholder = {
                                    Text(
                                        "Örn: Akşam Servisi Hazırlığı ve Görev Dağılımı",
                                        color = TextSecondary.copy(alpha = 0.65f),
                                        fontSize = 14.5.sp
                                    )
                                },
                                singleLine = true,
                                textStyle = LocalTextStyle.current.copy(
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BrandOffWhite
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = BrandGold,
                                    unfocusedBorderColor = BorderColor,
                                    focusedLabelColor = BrandGoldLight,
                                    focusedTextColor = BrandOffWhite,
                                    unfocusedTextColor = BrandOffWhite,
                                    focusedContainerColor = DarkBg,
                                    unfocusedContainerColor = DarkBg,
                                    cursorColor = BrandGold
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("announcement_title_input")
                            )
                        }

                        // 6. Mesaj Alanı (Çok satırlı, büyük ve rahat yazılabilir)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Duyuru Mesajı",
                                    color = TextSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (message.isNotEmpty()) {
                                    Text(
                                        text = "${message.length} karakter",
                                        color = TextSecondary.copy(alpha = 0.8f),
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = message,
                                onValueChange = { message = it },
                                placeholder = {
                                    Text(
                                        "Personelin ekranında ve anlık bildiriminde görünecek duyuru metnini buraya rahatça yazabilirsiniz...",
                                        color = TextSecondary.copy(alpha = 0.65f),
                                        fontSize = 14.sp,
                                        lineHeight = 21.sp
                                    )
                                },
                                minLines = 6,
                                maxLines = 14,
                                textStyle = LocalTextStyle.current.copy(
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    color = BrandOffWhite
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = BrandGold,
                                    unfocusedBorderColor = BorderColor,
                                    focusedLabelColor = BrandGoldLight,
                                    focusedTextColor = BrandOffWhite,
                                    unfocusedTextColor = BrandOffWhite,
                                    focusedContainerColor = DarkBg,
                                    unfocusedContainerColor = DarkBg,
                                    cursorColor = BrandGold
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("announcement_message_input")
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetScopeButton(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (isSelected) BrandGreenHover else DarkBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (isSelected) BrandGold.copy(alpha = 0.7f) else BorderColor),
        modifier = modifier
            .height(44.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) BrandGoldLight else TextSecondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = title,
                color = if (isSelected) BrandOffWhite else TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
