package com.example.ui

import com.example.ui.navIconDescription
import com.example.ui.screenHeading
import com.example.ui.NavLabel
import com.example.ui.CappedNavFontScale
import com.example.utils.CallStatus
import com.example.utils.PaymentLabel
import com.example.utils.FormatUtils
import com.example.utils.ShiftDateTimeUtils

import android.Manifest
import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.VolumeUp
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.LocationUtils
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.ui.components.okunurGenislik
import androidx.compose.runtime.saveable.rememberSaveable

// --- 5.4 WAITER SCREEN ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaiterMainScreen(
    viewModel: AppViewModel,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAnnouncementsScreen by remember { mutableStateOf(false) }
    var showHistoryScreen by remember { mutableStateOf(false) }
    val ordersEnabled = com.example.utils.FeatureFlags.ORDERS_ENABLED
    val readySnackbar = remember { SnackbarHostState() }
    val ownerLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    if (ordersEnabled) {
        // Garson fiş dinleyicisi: ekran ÖN PLANDAYKEN, sekmeden bağımsız. Dönüşte yeni snapshot → lastSeenHazirAt
        // tabanına göre arka planda hazır olanlar TEK ses + snackbar.
        DisposableEffect(ownerLifecycle) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_START -> viewModel.startMyTicketsListener()
                    androidx.lifecycle.Lifecycle.Event.ON_STOP -> viewModel.stopMyTicketsListener()
                    else -> Unit
                }
            }
            ownerLifecycle.lifecycle.addObserver(observer)
            onDispose { ownerLifecycle.lifecycle.removeObserver(observer); viewModel.stopMyTicketsListener() }
        }
        val alertContext = LocalContext.current
        // F8: garson ekranı ön plandayken hazır fiş FCM bildirimi bastırılır (uygulama içi ses + snackbar var).
        RegisterInAppTicketSound(com.example.utils.TicketPush.TYPE_READY)
        // F8: "Hazır fiş" bildirimine dokunuldu → Siparişler sekmesi (Siparişlerim bölümünü WaiterOrdersTab açar).
        val pushTarget by viewModel.pushTarget.collectAsStateWithLifecycle()
        LaunchedEffect(pushTarget) {
            if (pushTarget == com.example.utils.TicketPush.TARGET_MY_TICKETS) selectedTab = 1
            else if (pushTarget != null) viewModel.consumePushTarget()
        }
        LaunchedEffect(Unit) {
            viewModel.readyAlerts.collect { text ->
                com.example.utils.SoundSettingsManager.playTicketAlert(alertContext)
                readySnackbar.showSnackbar(text, duration = SnackbarDuration.Short)
            }
        }
    }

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

    // F2: bayrak açıkken Geçmiş, Profilim > "İşlem Geçmişim" satırından açılır.
    if (showHistoryScreen) {
        BackHandler { showHistoryScreen = false }
        WaiterHistoryScreen(viewModel = viewModel, onBackClick = { showHistoryScreen = false }, modifier = modifier)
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

    // 4-Tab Bottom Navigation: 1. Çağrılar, 2. Geçmiş (F2 bayrağı açıkken Siparişler), 3. Vardiyam, 4. Profilim (Fixed Order)
    val waiterTabs = listOf(
        Triple(0, "Çağrılar", Icons.Default.Notifications),
        if (ordersEnabled) Triple(1, "Siparişler", Icons.Default.Receipt) else Triple(1, "Geçmiş", Icons.Default.History),
        Triple(2, "Vardiyam", Icons.Default.AccessTime),
        Triple(3, "Profilim", Icons.Default.Person)
    )

    Scaffold(
        modifier = modifier.background(DarkBg),
        snackbarHost = { SnackbarHost(readySnackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (selectedTab) {
                            0 -> "Çağrılar"
                            1 -> if (ordersEnabled) "Siparişler" else "İşlem Geçmişim"
                            2 -> "Vardiyam"
                            else -> "Profilim"
                        },
                        style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(),
                        color = TextPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg),
                actions = {
                    if (selectedTab == 0) {
                        AnnouncementsBellButton(
                            unreadCount = unreadAnnouncementsCount,
                            onClick = {
                                ErrorUtils.safeUiAction(context) {
                                    showAnnouncementsScreen = true
                                }
                            },
                            modifier = Modifier.testTag("waiter_announcements_button"),
                            // Son eylem: rozet kutudan taşar (kırpılmaz), ekran kenarına değmesin.
                            trailingSpace = 16.dp
                        )
                    }
                }
            )
        },
        bottomBar = {
            CappedNavFontScale(waiterTabs.map { it.second }) { labelsOnlySelected ->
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
                                    // Okunmamış sayısı burada gösterilmez (yalnızca üst megafon + Profilim > Duyurular).
                                    Icon(icon, contentDescription = navIconDescription(label, isSelected, labelsOnlySelected))
                                }
                            },
                            label = { NavLabel(label, Modifier.testTag("waiter_nav_label_$index")) },
                            alwaysShowLabel = !labelsOnlySelected,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = BrandOffWhite,
                                selectedTextColor = BrandOffWhite,
                                indicatorColor = BrandGold.copy(alpha = 0.28f),
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary
                            ),
                            modifier = Modifier.testTag("waiter_tab_$index")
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
            // Çağrılar geniş ekranı sütunlara böler; diğer sekmeler okunur genişlikte ortalanır.
            Box(if (selectedTab == 0) Modifier.fillMaxSize() else Modifier.okunurGenislik().fillMaxHeight()) {
                when (selectedTab) {
                    0 -> NotificationsTab(viewModel, onOpenShiftTab = { selectedTab = 2 })
                    1 -> if (ordersEnabled) WaiterOrdersTab(viewModel) else WaiterHistoryTab(viewModel)
                    2 -> WaiterShiftTab(viewModel)
                    3 -> WaiterProfileTab(
                        viewModel = viewModel,
                        onNavigateToAnnouncements = { showAnnouncementsScreen = true },
                        onNavigateToSettings = { showSettings = true },
                        onNavigateToHistory = if (ordersEnabled) ({ showHistoryScreen = true }) else null
                    )
                }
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

/** F2: Geçmiş, Profilim'den açılan tam ekran (WaiterHistoryTab aynen). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaiterHistoryScreen(viewModel: AppViewModel, onBackClick: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("İşlem Geçmişim", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(), color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBackClick, modifier = Modifier.testTag("history_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        },
        containerColor = DarkBg
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).okunurGenislik()) { WaiterHistoryTab(viewModel) }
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
            val isHandled = CallStatus.isHandled(call.durum)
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
        FilterButtonRow(modifier = Modifier.padding(bottom = 12.dp), spacing = 8.dp) {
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
            EmptyStateMessage(
                icon = Icons.Default.History,
                title = "İşlem geçmişiniz bulunmuyor",
                description = "Onayladığınız veya işlem yaptığınız çağrılar burada listelenir.",
                modifier = Modifier.fillMaxSize().weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(myCalls, key = { it.id }) { call ->
                    val isApproved = CallStatus.isProcessed(call.durum)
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
                                        style = MaterialTheme.typography.headlineSmall)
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
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                if (isApproved) {
                                    Text(
                                        text = "✓ ${CallStatus.label(call.durum)}",
                                        color = StatusGreenText,
                                        style = MaterialTheme.typography.labelMedium)
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Close, contentDescription = null, tint = StatusRed, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "İptal",
                                            color = StatusRedText,
                                            style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            val actionTime = remember(call) {
                                val t = call.onaylandiAt?.toDate() ?: call.iptalAt?.toDate() ?: call.createdAt?.toDate()
                                if (t != null) {
                                    com.example.utils.RelativeTime.format(t.time, System.currentTimeMillis())
                                } else ""
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = actionTime,
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodySmall
                                )

                                if (call.tip == "siparis" && call.items.isNotEmpty()) {
                                    Text(
                                        text = "${call.items.size} ürün",
                                        color = BrandTextMuted,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }

                            // Ödeme etiketi: yalnızca hesap çağrısında ve alan varsa (boş satır çizilmez)
                            PaymentLabel.historyLine(call.tip, call.odemeYontemi)?.let { line ->
                                Text(
                                    text = line,
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(top = 2.dp).testTag("history_payment_label")
                                )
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

    var konumKaliciRet by remember { mutableStateOf(false) }
    var konumAciklama by remember { mutableStateOf(com.example.utils.KonumAciklama.Durum.KAPALI) }
    val startShiftPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
        val act = context as? Activity
        val gerekce = act != null && (act.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) ||
            act.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION))
        konumKaliciRet = com.example.utils.KonumAciklama.izinSonucu(fineGranted || coarseGranted, gerekce).first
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

    if (konumAciklama != com.example.utils.KonumAciklama.Durum.KAPALI) {
        val ayarlar = konumAciklama == com.example.utils.KonumAciklama.Durum.AYARLAR
        AlertDialog(
            onDismissRequest = { konumAciklama = com.example.utils.KonumAciklama.vazgec().first },
            containerColor = DarkSurface,
            title = { Text("Konum izni", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
            text = {
                Text(
                    if (ayarlar) "${com.example.utils.KonumAciklama.METIN}\n\n${com.example.utils.KonumAciklama.KALICI_RET_METNI}"
                    else com.example.utils.KonumAciklama.METIN,
                    color = TextSecondary, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("location_rationale_text")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val (yeni, eylem) = com.example.utils.KonumAciklama.devam(konumAciklama)
                        konumAciklama = yeni
                        when (eylem) {
                            com.example.utils.KonumAciklama.Eylem.SISTEM_IZNI_ISTE -> startShiftPermissionLauncher.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                            )
                            com.example.utils.KonumAciklama.Eylem.AYARLARI_AC -> com.example.utils.Gizlilik.uygulamaAyarlariniAc(context)
                            else -> Unit
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("location_rationale_continue")
                ) { Text(if (ayarlar) "Ayarları aç" else "Devam", color = BrandGoldLight, style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = {
                TextButton(
                    onClick = { konumAciklama = com.example.utils.KonumAciklama.vazgec().first },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("location_rationale_cancel")
                ) { Text("Vazgeç", color = TextSecondary, style = MaterialTheme.typography.labelLarge) }
            }
        )
    }

    val isShiftOpen = activeShift != null
    val isBreak = activeShift?.molada == true
    // Uzun mola (>= MOLA_UZUN_DK): Çağrılar kartıyla aynı uyarı metni; yalnızca gösterim, Firestore'a yazılmaz.
    val longBreakText = if (isBreak) ShiftDateTimeUtils.longBreakLabel(activeShift?.molaBaslangic, currentTime) else null
    val branchLocEnabled = currentBranch?.locationCheckEnabled ?: true

    // Confirmation dialog for ending shift to prevent accidental clicks
    // Çift dokunma koruması: işlem sürerken Molaya Çık/Moladan Dön devre dışı (durum değişince ya da 8 sn sonra açılır).
    var breakBusy by remember(isBreak) { mutableStateOf(false) }
    var showShortBreakConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(breakBusy) {
        if (breakBusy) {
            kotlinx.coroutines.delay(8_000)
            breakBusy = false
        }
    }
    val runBreakAction: () -> Unit = {
        breakBusy = true
        if (isBreak) {
            viewModel.endBreak(
                onSuccess = { Toast.makeText(context, "Moladan dönüldü", Toast.LENGTH_SHORT).show() },
                onError = { msg -> breakBusy = false; Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
            )
        } else {
            viewModel.startBreak(
                onSuccess = { Toast.makeText(context, "Molaya çıkıldı", Toast.LENGTH_SHORT).show() },
                onError = { msg -> breakBusy = false; Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
            )
        }
    }

    if (showShortBreakConfirm) {
        AlertDialog(
            onDismissRequest = { showShortBreakConfirm = false },
            containerColor = DarkSurface,
            title = { Text("Moladan Dön", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
            text = {
                Text(
                    text = "Mola 30 saniyeden kısa, yine de bitirilsin mi?",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showShortBreakConfirm = false
                        runBreakAction()
                    },
                    colors = dialogPrimaryButtonColors(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_short_break_end_button")
                ) { Text("Bitir", style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showShortBreakConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("cancel_short_break_end_button")
                ) { Text("Vazgeç", color = TextSecondary, style = MaterialTheme.typography.labelLarge) }
            }
        )
    }

    if (showEndShiftConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showEndShiftConfirmDialog = false },
            containerColor = DarkSurface,
            title = {
                Text(
                    text = "Vardiyayı Bitir",
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.screenHeading()
                )
            },
            text = {
                Text(
                    text = "Aktif vardiyanızı bitirmek istediğinize emin misiniz? Çağrı bildirimleri durdurulacaktır.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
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
                    Text("Vardiyayı Bitir", style = MaterialTheme.typography.titleMedium)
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

    // Uzun vardiya: >=12 sa amber, >=16 sa kırmızı (mola sırasında yalnızca mola rengi kalır).
    val shiftSeverity = if (isShiftOpen && !isBreak) ShiftDateTimeUtils.shiftSeverity(activeShift?.baslangic, currentTime)
        else ShiftDateTimeUtils.ShiftSeverity.NORMAL
    val severityColor = when (shiftSeverity) {
        ShiftDateTimeUtils.ShiftSeverity.VERY_LONG -> StatusRedText
        ShiftDateTimeUtils.ShiftSeverity.LONG -> StatusAmber
        ShiftDateTimeUtils.ShiftSeverity.NORMAL -> null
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
            border = BorderStroke(1.dp, severityColor?.copy(alpha = 0.7f) ?: if (isShiftOpen) (if (isBreak) StatusAmber.copy(alpha = 0.4f) else StatusGreen.copy(alpha = 0.4f)) else BorderColor),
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
                                isBreak -> longBreakText ?: "Molada"
                                else -> "Vardiya Açık — Çalışıyor"
                            },
                            color = if (isBreak && longBreakText != null) StatusAmber else TextPrimary,
                            style = MaterialTheme.typography.titleMedium)
                    }

                    // Durum başlıkta yazılı (nokta + metin); ayrı AKTİF/MOLA rozeti tekrar olduğu için yok.
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isShiftOpen) {
                    // Gün değişince "dün 21:34" olur; dakika çözünürlüğü yeterli (saniyelik tikte yeniden hesaplanmaz).
                    val startStr = remember(activeShift?.baslangic, currentTime / 60_000L) {
                        activeShift?.baslangic?.toDate()?.let {
                            ShiftDateTimeUtils.formatShiftStart(it.time, currentTime)
                        } ?: ""
                    }
                    val liveDuration = remember(activeShift?.baslangic, currentTime) {
                        ShiftDateTimeUtils.liveShiftDuration(activeShift?.baslangic, currentTime)
                    }
                    val elapsedStr = (liveDuration as? ShiftDateTimeUtils.LiveShiftDuration.Duration)?.text ?: "--"

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Başlangıç Zamanı", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                            Text(startStr.ifEmpty { "--:--" }, color = TextPrimary, style = MaterialTheme.typography.titleLarge)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Geçen Süre", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                            Text(elapsedStr.ifEmpty { ShiftDateTimeUtils.SHORT_BREAK_LABEL }, color = severityColor ?: BrandGoldLight, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    when (val d = liveDuration) {
                        is ShiftDateTimeUtils.LiveShiftDuration.TooLong -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(d.message, color = StatusAmber, style = MaterialTheme.typography.bodyMedium)
                        }
                        is ShiftDateTimeUtils.LiveShiftDuration.Unreadable -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(d.message, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                        }
                        is ShiftDateTimeUtils.LiveShiftDuration.Duration -> if (severityColor != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                ShiftDateTimeUtils.LONG_SHIFT_MESSAGE, color = severityColor,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.testTag("shift_long_warning")
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Vardiyanızı başlattığınızda çağrı bildirimlerini almaya başlar ve masalardan gelen istekleri yanıtlayabilirsiniz.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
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
                                        konumAciklama = com.example.utils.KonumAciklama.basla(false, konumKaliciRet).first
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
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
                        Text("Vardiyayı Başlat", style = MaterialTheme.typography.labelLarge)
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
                        style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BreakActionButton(
                            isBreak = isBreak,
                            enabled = !breakBusy,
                            onClick = {
                                if (isBreak && ShiftDateTimeUtils.isShortBreak(activeShift?.molaBaslangic, System.currentTimeMillis())) {
                                    showShortBreakConfirm = true
                                } else {
                                    runBreakAction()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )

                        OutlinedButton(
                            onClick = {
                                showEndShiftConfirmDialog = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("end_shift_button_tab"),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = StatusRedText
                            ),
                            border = BorderStroke(1.dp, StatusRed.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Vardiyayı Bitir", style = MaterialTheme.typography.labelLarge)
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
                            style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = ShiftDateTimeUtils.breakCountLabel(activeShiftBreaks.map { it.baslangic to it.bitis }),
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (activeShiftBreaks.isEmpty()) {
                        Text(
                            text = "Bu vardiyada henüz molaya çıkılmadı.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        activeShiftBreaks.forEachIndexed { idx, brk ->
                            if (idx > 0) {
                                HorizontalDivider(color = BorderColor, thickness = 1.dp, modifier = Modifier.padding(vertical = 6.dp))
                            }
                            val breakRow = ShiftDateTimeUtils.breakRowText(brk.baslangic, brk.bitis, currentTime)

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
                                    style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = breakRow.text,
                                    color = if (breakRow.warning) StatusAmber else TextSecondary,
                                    style = MaterialTheme.typography.bodyMedium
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
    onNavigateToSettings: () -> Unit,
    onNavigateToHistory: (() -> Unit)? = null
) {
    val privacyContext = LocalContext.current
    val userAd by viewModel.userAd.collectAsStateWithLifecycle()
    val userKullaniciAdi by viewModel.userKullaniciAdi.collectAsStateWithLifecycle()
    val userRole by viewModel.userRole.collectAsStateWithLifecycle()
    val currentBranch by viewModel.currentBranch.collectAsStateWithLifecycle()
    val profileActiveShift by viewModel.activeShift.collectAsStateWithLifecycle()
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
                Text("Çıkış Yap", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            },
            text = {
                Text(
                    if (profileActiveShift != null) "Oturumunuzu kapatmak istediğinize emin misiniz? Vardiyanız açık; çıkış vardiyayı bitirmez. Önce Vardiyam sekmesinden bitirmeniz önerilir."
                    else "Oturumunuzu kapatmak istediğinize emin misiniz?",
                    color = TextSecondary, style = MaterialTheme.typography.bodyMedium
                )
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
                    Text("Çıkış Yap", style = MaterialTheme.typography.titleMedium)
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
                Text("Uygulama Hakkında", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("QR Servis — Operasyon Yönetimi", color = BrandGoldLight, style = MaterialTheme.typography.labelLarge)
                    Text("Versiyon: ${com.aistudio.qrservis.pqwtzm.BuildConfig.VERSION_NAME}", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    Text("Altyapı: QRMENUOFFICIAL", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Garson & Yönetim Canlı Çağrı ve Operasyon Sistemi.", color = BrandOffWhite, style = MaterialTheme.typography.bodySmall)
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

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = userAd.ifEmpty { com.example.utils.Roles.label(userRole) },
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(
                        text = "@$userKullaniciAdi",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            color = BrandGreenHover,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, StatusGreen.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = com.example.utils.Roles.label(userRole),
                                color = StatusGreenText,
                                style = MaterialTheme.typography.labelMedium,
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
                                        style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = currentBranch?.ad ?: "",
                                        color = BrandOffWhite,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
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
                    title = "Duyurular",
                    subtitle = "Yönetim ve müdür duyuruları",
                    badge = if (unreadAnnouncementsCount > 0) "$unreadAnnouncementsCount yeni" else null,
                    badgeColor = BrandGold,
                    onClick = onNavigateToAnnouncements,
                    testTag = "profile_announcements_row"
                )

                HorizontalDivider(color = BorderColor, thickness = 1.dp)

                // F2: Geçmiş sekmesinin yeni yeri (yalnızca ORDERS_ENABLED iken verilir).
                if (onNavigateToHistory != null) {
                    ProfileMenuRow(
                        icon = Icons.Default.History,
                        title = "İşlem Geçmişim",
                        subtitle = "Tamamladığınız çağrılar",
                        onClick = onNavigateToHistory,
                        testTag = "profile_history_row"
                    )

                    HorizontalDivider(color = BorderColor, thickness = 1.dp)
                }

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
                    subtitle = "QR Servis · v${com.aistudio.qrservis.pqwtzm.BuildConfig.VERSION_NAME}",
                    onClick = { showAboutDialog = true },
                    testTag = "profile_about_row"
                )

                HorizontalDivider(color = BorderColor, thickness = 1.dp)

                ProfileMenuRow(
                    icon = Icons.Default.Lock,
                    title = com.example.utils.Gizlilik.POLITIKA_ETIKETI,
                    subtitle = "Tarayıcıda açılır",
                    onClick = { com.example.utils.Gizlilik.politikayiAc(privacyContext) },
                    testTag = "profile_privacy_row"
                )

                HorizontalDivider(color = BorderColor, thickness = 1.dp)

                // Logout option
                ProfileMenuRow(
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    title = "Çıkış Yap",
                    subtitle = "Hesaptan güvenli çıkış yapın",
                    titleColor = StatusRedText,
                    iconTint = StatusRed,
                    onClick = { showLogoutConfirmDialog = true },
                    testTag = "profile_logout_row"
                )
            }
        }
    }
}

/** Molaya Çık / Moladan Dön düğmesi (tek bileşen; işlem sürerken [enabled]=false). */
@Composable
fun BreakActionButton(isBreak: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(if (isBreak) "end_break_button_tab" else "start_break_button_tab"),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isBreak) BrandGreenHover else BrandSecondaryForest,
            contentColor = BrandOffWhite
        ),
        border = BorderStroke(1.dp, (if (isBreak) StatusGreen else StatusAmber).copy(alpha = 0.5f)),
        shape = RoundedCornerShape(10.dp)
    ) {
        Icon(
            if (isBreak) Icons.Default.PlayArrow else Icons.Default.Pause,
            contentDescription = null,
            tint = if (isBreak) StatusGreen else StatusAmber,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (isBreak) "Moladan Dön" else "Molaya Çık", style = MaterialTheme.typography.labelLarge)
    }
}
