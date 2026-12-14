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

// --- 5.4 WAITER SCREEN ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaiterMainScreen(
    viewModel: AppViewModel,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAnnouncementsScreen by remember { mutableStateOf(false) }

    val approvedCallInfo by viewModel.approvedCallEvent.collectAsStateWithLifecycle()
    val announcements by viewModel.announcements.collectAsStateWithLifecycle()
    val currentUserId = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    val unreadAnnouncementsCount = remember(announcements, currentUserId) {
        announcements.count { a ->
            (a.targetType == "all_staff" || a.targetType == "all" || a.targetType == "branch" || a.targetUserUid == currentUserId || a.targetUserId == currentUserId) &&
            !a.readUids.contains(currentUserId)
        }
    }

    val context = LocalContext.current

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
        WaiterAnnouncementsScreen(
            viewModel = viewModel,
            onBackClick = { showAnnouncementsScreen = false },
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

    // 4-Tab Bottom Navigation: 1. Çağrılar, 2. Geçmiş, 3. Vardiyam, 4. Profilim (Fixed Order)
    val waiterTabs = listOf(
        Triple(0, "Çağrılar", Icons.Default.Notifications),
        Triple(1, "Geçmiş", Icons.Default.History),
        Triple(2, "Vardiyam", Icons.Default.AccessTime),
        Triple(3, "Profilim", Icons.Default.Person)
    )

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (selectedTab) {
                            0 -> "Çağrılar"
                            1 -> "İşlem Geçmişim"
                            2 -> "Vardiyam"
                            else -> "Profilim"
                        },
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg),
                actions = {
                    if (selectedTab == 0) {
                        IconButton(
                            onClick = {
                                ErrorUtils.safeUiAction(context) {
                                    showAnnouncementsScreen = true
                                }
                            },
                            modifier = Modifier.testTag("waiter_announcements_button")
                        ) {
                            if (unreadAnnouncementsCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = BrandGold,
                                            contentColor = BrandDeepForest
                                        ) {
                                            Text(
                                                unreadAnnouncementsCount.toString(),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Campaign, contentDescription = "Duyurular", tint = BrandGoldLight)
                                }
                            } else {
                                Icon(Icons.Default.Campaign, contentDescription = "Duyurular", tint = TextSecondary)
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = DarkSurface,
                modifier = Modifier.testTag("waiter_bottom_nav")
            ) {
                waiterTabs.forEach { (index, label, icon) ->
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
                                            .width(16.dp)
                                            .height(2.dp)
                                            .background(BrandGold, RoundedCornerShape(1.dp))
                                    )
                                } else {
                                    Spacer(modifier = Modifier.height(2.dp))
                                }

                                if (index == 3 && unreadAnnouncementsCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = BrandGold,
                                                contentColor = BrandDeepForest
                                            ) {
                                                Text(
                                                    unreadAnnouncementsCount.toString(),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    ) {
                                        Icon(icon, contentDescription = label)
                                    }
                                } else {
                                    Icon(icon, contentDescription = label)
                                }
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
                        modifier = Modifier.testTag("waiter_tab_$index")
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
            when (selectedTab) {
                0 -> NotificationsTab(viewModel)
                1 -> WaiterHistoryTab(viewModel)
                2 -> WaiterShiftTab(viewModel)
                3 -> WaiterProfileTab(
                    viewModel = viewModel,
                    onNavigateToAnnouncements = { showAnnouncementsScreen = true },
                    onNavigateToSettings = { showSettings = true }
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

// --- WAITER TAB 2: GEÇMİŞ (Garson Kendi İşlem Geçmişi) ---
@Composable
fun WaiterHistoryTab(viewModel: AppViewModel) {
    val calls by viewModel.calls.collectAsStateWithLifecycle()
    val userBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val currentAd by viewModel.userAd.collectAsStateWithLifecycle()
    val currentUid = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "" }

    DisposableEffect(userBranchId) {
        if (userBranchId.isNotEmpty()) {
            viewModel.startCallsListener(userBranchId)
        }
        onDispose {
            viewModel.stopCallsListener()
        }
    }

    var filterType by remember { mutableIntStateOf(0) } // 0: Tümü, 1: Bugün

    val myCalls = remember(calls, currentUid, currentAd, filterType) {
        val todayStartMs = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        calls.filter { call ->
            val isMyAction = (call.onaylayanUid == currentUid ||
                    (call.onaylayanAd.isNotEmpty() && call.onaylayanAd == currentAd) ||
                    (call.iptalEdenAd.isNotEmpty() && call.iptalEdenAd == currentAd))
            val isHandled = call.durum == "onaylandi" || call.durum == "iptal"
            if (!isMyAction || !isHandled) return@filter false

            if (filterType == 1) {
                val actionTime = call.onaylandiAt?.toDate()?.time
                    ?: call.iptalAt?.toDate()?.time
                    ?: call.createdAt?.toDate()?.time
                    ?: 0L
                actionTime >= todayStartMs
            } else {
                true
            }
        }.sortedByDescending {
            it.onaylandiAt?.toDate()?.time ?: it.iptalAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Filter tabs (Tümü / Bugün)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Tümü", "Bugün").forEachIndexed { index, title ->
                val isSelected = filterType == index
                FilterTabButton(
                    title = title,
                    isSelected = isSelected,
                    onClick = { filterType = index },
                    testTag = "history_filter_tab_$index"
                )
            }
        }

        if (myCalls.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "İşlem geçmişiniz bulunmuyor",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Onayladığınız veya işlem yaptığınız çağrılar burada listelenir.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(myCalls, key = { it.id }) { call ->
                    val isApproved = call.durum == "onaylandi"
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("waiter_history_card_${call.id}"),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        border = BorderStroke(1.dp, if (isApproved) StatusGreen.copy(alpha = 0.35f) else StatusRed.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = FormatUtils.formatMasaTitle(call.masaNo),
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                    val badgeLabel = when (call.tip) {
                                        "siparis" -> "Sipariş"
                                        "hesap" -> "Hesap"
                                        else -> "Garson"
                                    }
                                    Surface(
                                        color = BrandGreenHover,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, BorderColor)
                                    ) {
                                        Text(
                                            text = badgeLabel,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = if (isApproved) "✓ Onaylandı" else "✕ İptal",
                                    color = if (isApproved) StatusGreen else StatusRed,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            val actionTime = remember(call) {
                                val t = call.onaylandiAt?.toDate() ?: call.iptalAt?.toDate() ?: call.createdAt?.toDate()
                                if (t != null) {
                                    java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.forLanguageTag("tr")).format(t)
                                } else ""
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = actionTime,
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )

                                if (call.tip == "siparis" && call.items.isNotEmpty()) {
                                    Text(
                                        text = "${call.items.size} ürün",
                                        color = BrandTextMuted,
                                        fontSize = 12.sp,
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

// --- WAITER TAB 3: VARDİYAM (Vardiya & Mola Yönetimi) ---
@Composable
fun WaiterShiftTab(viewModel: AppViewModel) {
    val activeShift by viewModel.activeShift.collectAsStateWithLifecycle()
    val activeShiftBreaks by viewModel.activeShiftBreaks.collectAsStateWithLifecycle()
    val currentBranch by viewModel.currentBranch.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showEndShiftConfirmDialog by remember { mutableStateOf(false) }

    var currentTime by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            currentTime = System.currentTimeMillis()
        }
    }

    val startShiftPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
        if (fineGranted || coarseGranted) {
            viewModel.startShiftWithLocationCheck(
                context = context,
                onSuccess = { Toast.makeText(context, "Vardiya başlatıldı", Toast.LENGTH_SHORT).show() },
                onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
            )
        } else {
            Toast.makeText(context, "Vardiya başlatmak için konum izni gerekli", Toast.LENGTH_LONG).show()
        }
    }

    val isShiftOpen = activeShift != null
    val isBreak = activeShift?.molada == true
    val branchLocEnabled = currentBranch?.locationCheckEnabled ?: true

    // Confirmation dialog for ending shift to prevent accidental clicks
    if (showEndShiftConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showEndShiftConfirmDialog = false },
            containerColor = DarkSurface,
            title = {
                Text(
                    text = "Vardiyayı Bitir",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Aktif vardiyanızı bitirmek istediğinize emin misiniz? Çağrı bildirimleri durdurulacaktır.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEndShiftConfirmDialog = false
                        viewModel.endShift(
                            onSuccess = {
                                Toast.makeText(context, "Vardiya sonlandırıldı", Toast.LENGTH_SHORT).show()
                            },
                            onError = { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusRed,
                        contentColor = BrandOffWhite
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("confirm_end_shift_button")
                ) {
                    Text("Vardiyayı Bitir", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEndShiftConfirmDialog = false },
                    modifier = Modifier.testTag("cancel_end_shift_button")
                ) {
                    Text("İptal", color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Status Card
        Card(
            modifier = Modifier.fillMaxWidth().testTag("waiter_shift_hero_card"),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.dp, if (isShiftOpen) (if (isBreak) StatusAmber.copy(alpha = 0.4f) else StatusGreen.copy(alpha = 0.4f)) else BorderColor),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(
                                    when {
                                        !isShiftOpen -> TextSecondary.copy(alpha = 0.5f)
                                        isBreak -> StatusAmber
                                        else -> StatusGreen
                                    },
                                    CircleShape
                                )
                        )
                        Text(
                            text = when {
                                !isShiftOpen -> "Vardiya Kapalı"
                                isBreak -> "Molada"
                                else -> "Vardiya Açık — Çalışıyor"
                            },
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }

                    if (isShiftOpen) {
                        Surface(
                            color = if (isBreak) StatusAmber.copy(alpha = 0.15f) else StatusGreen.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (isBreak) StatusAmber.copy(alpha = 0.35f) else StatusGreen.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = if (isBreak) "MOLA" else "AKTİF",
                                color = if (isBreak) StatusAmber else StatusGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isShiftOpen) {
                    val startStr = remember(activeShift?.baslangic) {
                        activeShift?.baslangic?.toDate()?.let {
                            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(it)
                        } ?: ""
                    }
                    val elapsedStr = remember(activeShift?.baslangic, currentTime) {
                        ShiftDateTimeUtils.formatLiveDuration(activeShift?.baslangic, currentTime)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Başlangıç Zamanı", color = TextSecondary, fontSize = 12.sp)
                            Text(startStr.ifEmpty { "--:--" }, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Geçen Süre", color = TextSecondary, fontSize = 12.sp)
                            Text(elapsedStr.ifEmpty { "0 saniye" }, color = BrandGoldLight, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        }
                    }
                } else {
                    Text(
                        text = "Vardiyanızı başlattığınızda çağrı bildirimlerini almaya başlar ve masalardan gelen istekleri yanıtlayabilirsiniz.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            ErrorUtils.safeUiAction(context, "Vardiya başlatılamadı") {
                                if (!branchLocEnabled) {
                                    viewModel.startShift(
                                        onSuccess = { Toast.makeText(context, "Vardiya başlatıldı", Toast.LENGTH_SHORT).show() },
                                        onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
                                    )
                                } else {
                                    if (LocationUtils.hasLocationPermission(context)) {
                                        viewModel.startShiftWithLocationCheck(
                                            context = context,
                                            onSuccess = { Toast.makeText(context, "Vardiya başlatıldı", Toast.LENGTH_SHORT).show() },
                                            onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
                                        )
                                    } else {
                                        startShiftPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("start_shift_button_tab"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrandGreenHover,
                            contentColor = BrandOffWhite
                        ),
                        border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Vardiyayı Başlat", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Active shift actions (Break & End Shift)
        if (isShiftOpen) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, BorderColor),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Vardiya İşlemleri",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isBreak) {
                            Button(
                                onClick = {
                                    viewModel.endBreak(
                                        onSuccess = { Toast.makeText(context, "Moladan dönüldü", Toast.LENGTH_SHORT).show() },
                                        onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .testTag("end_break_button_tab"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BrandGreenHover,
                                    contentColor = BrandOffWhite
                                ),
                                border = BorderStroke(1.dp, StatusGreen.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = StatusGreen, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Moladan Dön", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        } else {
                            Button(
                                onClick = {
                                    viewModel.startBreak(
                                        onSuccess = { Toast.makeText(context, "Molaya çıkıldı", Toast.LENGTH_SHORT).show() },
                                        onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .testTag("start_break_button_tab"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BrandSecondaryForest,
                                    contentColor = BrandOffWhite
                                ),
                                border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Pause, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Molaya Çık", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                showEndShiftConfirmDialog = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("end_shift_button_tab"),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = StatusRed
                            ),
                            border = BorderStroke(1.dp, StatusRed.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Vardiyayı Bitir", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            // Mola Geçmişi (Break History)
            Card(
                modifier = Modifier.fillMaxWidth().testTag("waiter_break_history_card"),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, BorderColor),
                shape = RoundedCornerShape(14.dp)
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
                        Text(
                            text = "Mola Geçmişi",
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "${activeShiftBreaks.size} mola",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (activeShiftBreaks.isEmpty()) {
                        Text(
                            text = "Bu vardiyada henüz molaya çıkılmadı.",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        activeShiftBreaks.forEachIndexed { idx, brk ->
                            if (idx > 0) {
                                HorizontalDivider(color = BorderColor, thickness = 1.dp, modifier = Modifier.padding(vertical = 6.dp))
                            }
                            val startFormatted = brk.baslangic?.toDate()?.let {
                                java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(it)
                            } ?: "--:--"
                            val endFormatted = brk.bitis?.toDate()?.let {
                                java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(it)
                            } ?: "Devam ediyor"

                            val durationStr = if (brk.baslangic != null && brk.bitis != null) {
                                val diffMs = brk.bitis.toDate().time - brk.baslangic.toDate().time
                                ShiftDateTimeUtils.formatDurationDetailed(diffMs)
                            } else if (brk.baslangic != null) {
                                val liveDiffMs = (currentTime - brk.baslangic.toDate().time).coerceAtLeast(0L)
                                ShiftDateTimeUtils.formatDurationDetailed(liveDiffMs)
                            } else {
                                "Veri eksik"
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Mola ${activeShiftBreaks.size - idx}",
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "$startFormatted – $endFormatted ($durationStr)",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- WAITER TAB 4: PROFİLİM (Hesap & Ayarlar) ---
@Composable
fun WaiterProfileTab(
    viewModel: AppViewModel,
    onNavigateToAnnouncements: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val userAd by viewModel.userAd.collectAsStateWithLifecycle()
    val userKullaniciAdi by viewModel.userKullaniciAdi.collectAsStateWithLifecycle()
    val currentBranch by viewModel.currentBranch.collectAsStateWithLifecycle()
    val announcements by viewModel.announcements.collectAsStateWithLifecycle()
    val currentUserId = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    val unreadAnnouncementsCount = remember(announcements, currentUserId) {
        announcements.count { a ->
            (a.targetType == "all_staff" || a.targetType == "all" || a.targetType == "branch" || a.targetUserUid == currentUserId || a.targetUserId == currentUserId) &&
            !a.readUids.contains(currentUserId)
        }
    }

    var showLogoutConfirmDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    if (showLogoutConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirmDialog = false },
            containerColor = DarkSurface,
            title = {
                Text("Çıkış Yap", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text("Oturumunuzu kapatmak istediğinize emin misiniz?", color = TextSecondary, fontSize = 14.sp)
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirmDialog = false
                        viewModel.logout()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusRed,
                        contentColor = BrandOffWhite
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("confirm_logout_button")
                ) {
                    Text("Çıkış Yap", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLogoutConfirmDialog = false },
                    modifier = Modifier.testTag("cancel_logout_button")
                ) {
                    Text("İptal", color = TextSecondary)
                }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            containerColor = DarkSurface,
            title = {
                Text("Uygulama Hakkında", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("QR Servis — Operasyon Yönetimi", color = BrandGoldLight, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Versiyon: 29.0", color = TextSecondary, fontSize = 13.sp)
                    Text("Altyapı: QRMENUOFFICIAL", color = TextSecondary, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Garson & Yönetim Canlı Çağrı ve Operasyon Sistemi.", color = BrandOffWhite, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) {
                    Text("Tamam", color = BrandGold)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // User Profile Header Card
        Card(
            modifier = Modifier.fillMaxWidth().testTag("waiter_profile_header_card"),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.dp, BorderColor),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .background(BrandGreenHover, CircleShape)
                        .border(1.dp, BrandGold.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = BrandOffWhite,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column {
                    Text(
                        text = userAd.ifEmpty { "Garson" },
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        text = "@$userKullaniciAdi",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            color = BrandGreenHover,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, StatusGreen.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "Garson",
                                color = StatusGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (currentBranch?.ad?.isNotEmpty() == true) {
                            Surface(
                                color = BrandSecondaryForest,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, BorderColor)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "Şube: ",
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Normal
                                    )
                                    Text(
                                        text = currentBranch?.ad ?: "",
                                        color = BrandOffWhite,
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

        // Action Options
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.dp, BorderColor),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Announcements option
                ProfileMenuRow(
                    icon = Icons.Default.Campaign,
                    title = "Müdür Duyuruları",
                    subtitle = "Şube yönetiminden gelen mesajlar",
                    badge = if (unreadAnnouncementsCount > 0) "$unreadAnnouncementsCount yeni" else null,
                    badgeColor = BrandGold,
                    onClick = onNavigateToAnnouncements,
                    testTag = "profile_announcements_row"
                )

                HorizontalDivider(color = BorderColor, thickness = 1.dp)

                // Sound & Notification Settings option
                ProfileMenuRow(
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    title = "Ses ve Bildirim Ayarları",
                    subtitle = "Zil sesleri, ses seviyesi ve titreşim",
                    onClick = onNavigateToSettings,
                    testTag = "profile_settings_row"
                )

                HorizontalDivider(color = BorderColor, thickness = 1.dp)

                // About app option
                ProfileMenuRow(
                    icon = Icons.Default.Info,
                    title = "Uygulama Hakkında",
                    subtitle = "QR Servis Operasyon Paneli v29.0",
                    onClick = { showAboutDialog = true },
                    testTag = "profile_about_row"
                )

                HorizontalDivider(color = BorderColor, thickness = 1.dp)

                // Logout option
                ProfileMenuRow(
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    title = "Çıkış Yap",
                    subtitle = "Hesaptan güvenli çıkış yapın",
                    titleColor = StatusRed,
                    iconTint = StatusRed,
                    onClick = { showLogoutConfirmDialog = true },
                    testTag = "profile_logout_row"
                )
            }
        }
    }
}
