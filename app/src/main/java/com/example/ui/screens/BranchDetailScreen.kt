package com.example.ui


import com.example.ui.screenHeading
import com.example.ui.SelectedCheck
import com.example.ui.selectedChip
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.ActiveToggle
import com.example.ui.ActiveSwitchRow
import com.example.ui.labeledSwitch
import com.example.utils.LocationUtils
import com.example.utils.ErrorUtils
import com.example.utils.Roles
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel
import kotlinx.coroutines.launch
import com.example.ui.components.okunurGenislik
import androidx.compose.runtime.saveable.rememberSaveable

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchDetailScreen(
    viewModel: AppViewModel,
    branchId: String,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onBackClick()
    }

    val branches by viewModel.branches.collectAsStateWithLifecycle()
    val branchUsers by viewModel.branchUsers.collectAsStateWithLifecycle()
    val announcements by viewModel.announcements.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val branch = remember(branches, branchId) {
        branches.find { it.id == branchId }
    }

    var branchSection by rememberSaveable { mutableIntStateOf(0) } // 0: Users, 1: Personel, 2: Duyurular, 3: Sube
    var userFilter by remember { mutableStateOf("all") } // all, mudur, garson, active, passive

    // Dialog states
    var showAddUserDialog by remember { mutableStateOf(false) }
    var selectedUserForEdit by remember { mutableStateOf<User?>(null) }
    var selectedUserForPassword by remember { mutableStateOf<User?>(null) }
    var userToDelete by remember { mutableStateOf<User?>(null) }
    // Admin turu: arama (8) ve toplu pasif (9) bayraksız; yönet/tam silme (1–7) USER_ADMIN_V2_ENABLED.
    var userSearch by remember { mutableStateOf("") }
    var bulkMode by remember { mutableStateOf(false) }
    var bulkSelection by remember { mutableStateOf(com.example.utils.TopluSecim()) }
    var userToManage by remember { mutableStateOf<User?>(null) }
    var userToFullDelete by remember { mutableStateOf<User?>(null) }
    var createdPassword by remember { mutableStateOf(com.example.utils.TekSeferlikSifre()) }
    var createdAccount by remember { mutableStateOf("") }
    // Geri alınması zor işlemler (pasife alma, duyuru silme) için ortak onay.
    var pendingConfirm by remember { mutableStateOf<PendingConfirm?>(null) }
    val setUserActive: (User, Boolean) -> Unit = { u, newStatus ->
        val apply = {
            viewModel.updateUserActiveStatus(
                uid = u.uid,
                aktif = newStatus,
                onSuccess = { Toast.makeText(context, ActiveToggle.userResultMessage(newStatus), Toast.LENGTH_SHORT).show() },
                onError = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            )
        }
        // Pasife alma onaylı, aktifleştirme onaysız (müdür ekranıyla aynı karar: ActiveToggle).
        val c = ActiveToggle.userConfirmation(u.ad.ifEmpty { u.kullaniciAdi }, newStatus)
        if (c == null) apply() else pendingConfirm = PendingConfirm(c.title, c.message, c.confirmLabel, "user_deactivate", apply)
    }
    var showSendAnnouncementDialog by remember { mutableStateOf(false) }
    var showEditBranchDialog by remember { mutableStateOf(false) }
    var showDeleteBranchDialog by remember { mutableStateOf(false) }
    // KVKK (BRANCH_DELETE_V2_ENABLED): tam silme akışı ekranı.
    var showBranchDeleteV2 by remember { mutableStateOf(false) }
    var showRenewApiKeyDialog by remember { mutableStateOf(false) }
    var showManualLocationDialog by remember { mutableStateOf(false) }
    var showMapLocationDialog by remember { mutableStateOf(false) }
    var showMenuScreen by remember { mutableStateOf(false) }
    var showStationsScreen by remember { mutableStateOf(false) }

    val currentUserRole by viewModel.userRole.collectAsStateWithLifecycle()
    val currentUserBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val canEditLocation = currentUserRole == "admin" || (currentUserRole == "mudur" && (currentUserBranchId == branchId || currentUserBranchId.isBlank()))
    val coroutineScope = rememberCoroutineScope()

    // Add user inputs
    var userAd by remember { mutableStateOf("") }
    var userKullaniciAdi by remember { mutableStateOf("") }
    var userSifre by remember { mutableStateOf("") }
    var userSifreVisible by remember { mutableStateOf(false) }
    var userSaving by remember { mutableStateOf(false) }
    var userRol by remember { mutableStateOf("mudur") }

    // Branch Settings states
    var isApiKeyVisible by remember { mutableStateOf(false) }

    LaunchedEffect(branchId) {
        viewModel.listenToBranchUsers(branchId)
        viewModel.startAnnouncementsListener(branchId)
    }

    DisposableEffect(branchId) {
        onDispose {
            viewModel.stopListeningToBranchUsers()
            viewModel.stopAnnouncementsListener()
        }
    }

    // F2: admin menü görünümü (yalnızca okuma + tükendi). Efektlerden SONRA: şube dinleyicileri kapanmasın.
    val showMenuButton = com.example.utils.FeatureFlags.ORDERS_ENABLED && currentUserRole == "admin"
    if (showStationsScreen && showMenuButton) {
        StationPickerScreen(viewModel = viewModel, fixedBranchId = branchId, onBack = { showStationsScreen = false }, modifier = modifier)
        return
    }
    if (showBranchDeleteV2 && com.example.utils.FeatureFlags.BRANCH_DELETE_V2_ENABLED && branch != null) {
        IsletmeSilmeEkrani(viewModel = viewModel, branch = branch, onBack = { showBranchDeleteV2 = false }, onBitti = { showBranchDeleteV2 = false; onBackClick() })
        return
    }
    if (showMenuScreen && showMenuButton) {
        MenuScreen(viewModel = viewModel, branchId = branchId, onBack = { showMenuScreen = false }, modifier = modifier)
        return
    }

    // Filtre çipleri: sayısı 0 olan rol çipi gizlenir; seçili çip gizlenirse "Tümü"ne düşer.
    val filterChips = remember(branchUsers) { com.example.utils.UserFilters.chips(branchUsers) }
    val activeFilter = com.example.utils.UserFilters.effectiveFilter(userFilter, filterChips)
    val chipUsers = remember(branchUsers, activeFilter) { com.example.utils.UserFilters.apply(branchUsers, activeFilter) }
    val filteredUsers = remember(chipUsers, userSearch) { com.example.utils.KullaniciArama.suz(chipUsers, userSearch) }
    val activeShifts by viewModel.branchActiveShifts.collectAsStateWithLifecycle()
    val lastSignIns by viewModel.lastSignIns.collectAsStateWithLifecycle()
    val myUid = remember { viewModel.myUid }

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(branch?.ad ?: "Şube Detayı", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(), color = TextPrimary)
                        // Alt satır ad ile aynıysa (Plus / plus) gizlenir.
                        com.example.utils.BranchLabels.subtitle(branch?.ad, branch?.slug)?.let {
                            Text(it, color = TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("branch_subtitle"))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg),
                actions = {
                    BranchDetailTopBarActions(
                        showMenuButton = showMenuButton,
                        onStations = { ErrorUtils.safeUiAction(context) { showStationsScreen = true } },
                        onMenu = { ErrorUtils.safeUiAction(context) { showMenuScreen = true } }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        ErrorUtils.safeUiAction(context) {
                            onBackClick()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextPrimary)
                    }
                }
            )
        },
        floatingActionButton = {
            if (branchSection == 0) {
                FloatingActionButton(
                    onClick = {
                        ErrorUtils.safeUiAction(context) {
                            userAd = ""
                            userKullaniciAdi = ""
                            userSifre = ""
                            userRol = "mudur"
                            showAddUserDialog = true
                        }
                    },
                    containerColor = BrandGreenHover,
                    contentColor = BrandOffWhite,
                    shape = CircleShape,
                    modifier = Modifier
                        .testTag("add_user_fab")
                        .border(1.dp, BrandGold.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Kullanıcı Ekle", tint = BrandOffWhite)
                }
            } else if (branchSection == 2) {
                FloatingActionButton(
                    onClick = {
                        showSendAnnouncementDialog = true
                    },
                    containerColor = BrandGreenHover,
                    contentColor = BrandOffWhite,
                    shape = CircleShape,
                    modifier = Modifier
                        .testTag("fab_send_announcement")
                        .border(1.dp, BrandGold.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(Icons.Default.Campaign, contentDescription = "Duyuru Gönder", tint = BrandGoldLight)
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
            if (branch == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = BrandGold)
                }
            } else {
                Column(modifier = Modifier.okunurGenislik(840.dp).fillMaxHeight()) {
                    // Navigation Tabs (Adaptive, responsive, no clipping on 320/360/390/1366dp)
                    AdaptiveBranchTabRow(
                        selectedTabIndex = branchSection,
                        onTabSelected = { branchSection = it }
                    )

                    // Tab Body
                    when (branchSection) {
                        0 -> {
                            // --- TAB 0: KULLANICILAR ---
                            // "şu an vardiyada" rozeti: Personel sekmesiyle aynı dinleyici; sekme değişince kapanır (önce eski dispose).
                            DisposableEffect(branchId) {
                                viewModel.startBranchActiveShiftsListener(branchId)
                                onDispose { viewModel.stopBranchActiveShiftsListener() }
                            }
                            val userUids = remember(branchUsers) { branchUsers.map { it.uid } }
                            LaunchedEffect(userUids) {
                                if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) viewModel.loadLastSignIns(userUids)
                            }
                            val nowMs = remember(lastSignIns) { System.currentTimeMillis() }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(vertical = 12.dp)
                            ) {
                                KullaniciAramaAlani(
                                    sorgu = userSearch,
                                    onChange = { userSearch = it },
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                                Box(Modifier.padding(horizontal = 8.dp)) {
                                    TopluSecimCubugu(
                                        secimModu = bulkMode,
                                        adet = bulkSelection.adet,
                                        onSecimModu = { bulkMode = it; bulkSelection = bulkSelection.temizle() },
                                        onTumu = { bulkSelection = bulkSelection.tumunu(filteredUsers, myUid) },
                                        onPasif = {
                                            val targets = bulkSelection.hedefler(branchUsers)
                                            pendingConfirm = PendingConfirm(
                                                "Toplu pasife al", com.example.utils.TopluSecim.onayMetni(targets.size), "Pasife al", "bulk_deactivate"
                                            ) {
                                                viewModel.bulkDeactivate(
                                                    users = targets,
                                                    onSuccess = { n ->
                                                        bulkMode = false; bulkSelection = bulkSelection.temizle()
                                                        Toast.makeText(context, "$n kullanıcı pasife alındı.", Toast.LENGTH_SHORT).show()
                                                    },
                                                    onError = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                                                )
                                            }
                                        }
                                    )
                                }
                                // Filtre çipleri: LazyRow + contentPadding → kenardan kenara kayar, ilk/son çip kesilmez.
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth().testTag("user_filter_row"),
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(filterChips, key = { it.key }) { chip ->
                                        val isSelected = activeFilter == chip.key
                                        Surface(
                                            modifier = Modifier.selectedChip(isSelected).clickable { userFilter = chip.key }.testTag("user_filter_${chip.key}"),
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (isSelected) BrandGreenHover else DarkSurfaceSecondary,
                                            border = BorderStroke(1.dp, if (isSelected) BrandGold.copy(alpha = 0.6f) else BorderColor.copy(alpha = 0.3f))
                                        ) {
                                            Row(
                                                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                SelectedCheck(isSelected)
                                                Text(
                                                    text = "${chip.label} (${chip.count})",
                                                    color = if (isSelected) BrandOffWhite else TextSecondary,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                if (filteredUsers.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .padding(horizontal = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                imageVector = Icons.Default.PeopleOutline,
                                                contentDescription = null,
                                                tint = TextSecondary.copy(alpha = 0.5f),
                                                modifier = Modifier.size(48.dp)
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                if (branchUsers.isEmpty()) "Bu şubede henüz kullanıcı yok. Eklemek için + düğmesine dokunun."
                                                else if (userSearch.isNotBlank()) "\"$userSearch\" ile eşleşen kullanıcı yok."
                                                else "Bu filtreye uygun kullanıcı bulunamadı.",
                                                color = TextSecondary, style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                                        contentPadding = PaddingValues(bottom = 88.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        items(filteredUsers, key = { it.uid }) { u ->
                                            Card(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    // Pasif kullanıcı kartı soluk (anahtar yine açılabilir).
                                                    .alpha(if (u.aktif) 1f else 0.6f)
                                                    .testTag("user_card_${u.uid}"),
                                                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(0.5.dp, BorderColor.copy(alpha = 0.35f))
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(14.dp)
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (bulkMode) {
                                                        val selectable = bulkSelection.secilebilir(u, myUid)
                                                        Checkbox(
                                                            checked = u.uid in bulkSelection.secili,
                                                            onCheckedChange = { bulkSelection = bulkSelection.degistir(u, myUid) },
                                                            enabled = selectable,
                                                            modifier = Modifier
                                                                .semantics { contentDescription = "${u.ad.ifEmpty { u.kullaniciAdi }} seç" }
                                                                .testTag("user_bulk_check_${u.uid}")
                                                        )
                                                    }
                                                    // Kullanıcı bilgisi TEK odak (ad, rol, kullanıcı adı); anahtar ve düğmeler ayrı odak.
                                                    Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}.testTag("user_info_${u.uid}")) {
                                                    // Top Row: Ad Soyad, Rol Rozeti (durum yalnızca alttaki anahtar + etiketinde)
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = u.ad.ifBlank { u.kullaniciAdi },
                                                            color = TextPrimary,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            modifier = Modifier.weight(1f)
                                                        )

                                                        // Role Badge
                                                        Box(
                                                            modifier = Modifier
                                                                .background(
                                                                    if (u.rol == "mudur") BrandGold.copy(alpha = 0.15f) else BrandGreenHover,
                                                                    RoundedCornerShape(6.dp)
                                                                )
                                                                .border(0.5.dp, if (u.rol == "mudur") BrandGold.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(6.dp))
                                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                                        ) {
                                                            Text(
                                                                text = Roles.label(u.rol),
                                                                color = if (u.rol == "mudur") BrandGoldLight else BrandOffWhite,
                                                                style = MaterialTheme.typography.bodySmall)
                                                        }
                                                    }

                                                    Spacer(modifier = Modifier.height(4.dp))

                                                    // Second Row: @kullaniciadi
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = com.example.utils.IsletmeKodu.kartEtiketi(u.kullaniciAdi, u.isletmeKodu),
                                                            color = TextSecondary,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                    }
                                                    KullaniciDurumSatiri(
                                                        vardiyada = activeShifts.containsKey(u.uid),
                                                        sonGirisMs = lastSignIns[u.uid],
                                                        sonGirisYuklendi = com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED && u.uid in lastSignIns,
                                                        nowMs = nowMs,
                                                        tag = "user_status_${u.uid}"
                                                    )

                                                    }
                                                    }
                                                    Spacer(modifier = Modifier.height(10.dp))
                                                    HorizontalDivider(color = BorderColor.copy(alpha = 0.25f), thickness = 0.5.dp)
                                                    Spacer(modifier = Modifier.height(6.dp))

                                                    // Actions Row: Aktif/Pasif toggle switch + Action buttons
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        // Aktif/Pasif anahtarı (müdür Ekip sekmesiyle aynı bileşen)
                                                        ActiveSwitchRow(
                                                            name = u.ad.ifEmpty { u.kullaniciAdi },
                                                            checked = u.aktif,
                                                            onChange = { setUserActive(u, it) },
                                                            tag = "user_active_switch_${u.uid}",
                                                            textStyle = MaterialTheme.typography.bodySmall,
                                                            gap = 4.dp
                                                        )

                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            // Password management for both Manager and Garson
                                                            if (com.example.utils.FeatureFlags.PASSWORD_UPDATE_ENABLED && u.rol in com.example.utils.Roles.ALL && u.rol != com.example.utils.Roles.ADMIN) {
                                                                IconButton(
                                                                    onClick = {
                                                                        selectedUserForPassword = u
                                                                    },
                                                                    modifier = Modifier.testTag("user_password_btn_${u.uid}")
                                                                ) {
                                                                    Icon(Icons.Default.Key, contentDescription = "${u.ad.ifEmpty { u.kullaniciAdi }} şifre yönetimi", tint = BrandGoldLight)
                                                                }
                                                            }

                                                            if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) {
                                                                IconButton(onClick = { userToManage = u }, modifier = Modifier.testTag("user_manage_btn_${u.uid}")) {
                                                                    Icon(Icons.Default.ManageAccounts, contentDescription = "${u.ad.ifEmpty { u.kullaniciAdi }} hesabını yönet", tint = BrandGoldLight)
                                                                }
                                                            }

                                                            // Edit User
                                                            IconButton(
                                                                onClick = {
                                                                    selectedUserForEdit = u
                                                                },
                                                                modifier = Modifier.testTag("edit_user_btn_${u.uid}")
                                                            ) {
                                                                Icon(Icons.Default.Edit, contentDescription = "${u.ad.ifEmpty { u.kullaniciAdi }} bilgilerini düzenle", tint = TextSecondary)
                                                            }

                                                            // Delete User
                                                            IconButton(
                                                                onClick = {
                                                                    if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) userToFullDelete = u else userToDelete = u
                                                                },
                                                                modifier = Modifier.testTag("delete_user_button_${u.uid}")
                                                            ) {
                                                                Icon(Icons.Default.Delete, contentDescription = "${u.ad.ifEmpty { u.kullaniciAdi }} kullanıcısını sil", tint = StatusRedText)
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
                        1 -> {
                            // --- TAB 1: PERSONEL CANLI DURUMU ---
                            PersonelTab(viewModel = viewModel, targetBranchId = branch.id)
                        }
                        2 -> {
                            // --- TAB 2: DUYURULAR ---
                            val branchAnnouncements = remember(announcements, branch.id) {
                                announcements.filter { it.branchId == branch.id || it.branchId == "all" }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                // Top Action Banner
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showSendAnnouncementDialog = true },
                                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .background(BrandGreenHover, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Campaign, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(20.dp))
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Yeni Personel Duyurusu", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                                            Text("Personellere operasyonel bilgi iletin", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextSecondary)
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                Text(
                                    text = "Duyuru Geçmişi (${branchAnnouncements.size})",
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.titleMedium)

                                Spacer(modifier = Modifier.height(8.dp))

                                if (branchAnnouncements.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                imageVector = Icons.Default.Campaign,
                                                contentDescription = null,
                                                tint = TextSecondary.copy(alpha = 0.4f),
                                                modifier = Modifier.size(48.dp)
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text("Henüz duyuru gönderilmemiş.", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(bottom = 88.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        items(branchAnnouncements, key = { it.id }) { a ->
                                            Card(
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(0.5.dp, BorderColor.copy(alpha = 0.35f))
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(14.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = a.title,
                                                            color = TextPrimary,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            modifier = Modifier.weight(1f)
                                                        )

                                                        // Target badge
                                                        val targetText = when (a.targetType) {
                                                            "all_staff" -> "Tüm Personel (Tüm Şubeler)"
                                                            "all" -> if (a.branchId == "all") "Tüm Şubeler" else "Tüm Garsonlar"
                                                            "branch" -> if (a.targetBranchName.isNotEmpty()) a.targetBranchName else "Şube"
                                                            "user" -> a.targetUserName.ifBlank { "Belirli Personel" }
                                                            else -> "Tüm Personel"
                                                        }
                                                        Box(
                                                            modifier = Modifier
                                                                .background(BrandGreenHover.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(targetText, color = BrandGoldLight, style = MaterialTheme.typography.bodySmall)
                                                        }
                                                    }

                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    Text(a.message, color = BrandOffWhite, style = MaterialTheme.typography.bodyMedium)

                                                    Spacer(modifier = Modifier.height(10.dp))
                                                    HorizontalDivider(color = BorderColor.copy(alpha = 0.25f), thickness = 0.5.dp)
                                                    Spacer(modifier = Modifier.height(8.dp))

                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        // Read Status
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            if (a.targetType == "user") {
                                                                val isRead = a.targetUserUid.isNotEmpty() && a.readUids.contains(a.targetUserUid)
                                                                Icon(
                                                                    imageVector = if (isRead) Icons.Default.CheckCircle else Icons.Default.Schedule,
                                                                    contentDescription = null,
                                                                    tint = if (isRead) StatusGreen else StatusAmber,
                                                                    modifier = Modifier.size(14.dp)
                                                                )
                                                                Spacer(modifier = Modifier.width(4.dp))
                                                                Text(
                                                                    text = if (isRead) "Okundu" else "Henüz Okunmadı",
                                                                    color = if (isRead) StatusGreenText else StatusAmber,
                                                                    style = MaterialTheme.typography.bodySmall
                                                                )
                                                            } else {
                                                                Icon(
                                                                    imageVector = Icons.Default.Visibility,
                                                                    contentDescription = null,
                                                                    tint = BrandTextMuted,
                                                                    modifier = Modifier.size(14.dp)
                                                                )
                                                                Spacer(modifier = Modifier.width(4.dp))
                                                                Text(
                                                                    text = "${a.readUids.size} kişi okudu",
                                                                    color = BrandTextMuted,
                                                                    style = MaterialTheme.typography.bodySmall
                                                                )
                                                            }
                                                        }

                                                        // Date & Delete action
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            val dateStr = a.createdAt?.toDate()?.let {
                                                                com.example.utils.RelativeTime.format(it.time, System.currentTimeMillis())
                                                            } ?: ""
                                                            Text(dateStr, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            IconButton(
                                                                onClick = {
                                                                    pendingConfirm = PendingConfirm(
                                                                        "Duyuru silinsin mi?",
                                                                        "\"${a.title}\" duyurusu tüm personelden kaldırılır. Bu işlem geri alınamaz.",
                                                                        "Sil", "announcement_delete"
                                                                    ) {
                                                                        viewModel.deleteAnnouncement(
                                                                            announcementId = a.id,
                                                                            onSuccess = { Toast.makeText(context, "Duyuru silindi.", Toast.LENGTH_SHORT).show() },
                                                                            onError = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                                                                        )
                                                                    }
                                                                },
                                                                modifier = Modifier.minimumInteractiveComponentSize().testTag("announcement_delete_${a.id}")
                                                            ) {
                                                                Icon(Icons.Default.Delete, contentDescription = "Duyuruyu sil", tint = TextSecondary, modifier = Modifier.size(20.dp))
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
                        3 -> {
                            // --- TAB 3: ŞUBE ---
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                // 1. ŞUBE BİLGİLERİ
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(0.5.dp, BorderColor.copy(alpha = 0.35f))
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text("Şube Bilgisi", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                                                Text("Şube adı ve web slug bağlantısı", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                                            }
                                            IconButton(onClick = { showEditBranchDialog = true }) {
                                                Icon(Icons.Default.Edit, contentDescription = "Şube bilgilerini düzenle", tint = BrandGoldLight)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        HorizontalDivider(color = BorderColor.copy(alpha = 0.3f), thickness = 0.5.dp)
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Şube Adı:", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                                            Text(branch.ad, color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Şube Slug:", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                                            Text("@${branch.slug}", color = TealAccent, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }

                                // 2. KONUM DOĞRULAMA & GPS
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(0.5.dp, BorderColor.copy(alpha = 0.35f))
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Default.LocationOn, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(20.dp))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text("Konum Doğrulama & GPS", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            "Garsonların vardiyaya yalnızca şube sınırları içerisinde başlayabilmesini sağlar.",
                                            color = TextSecondary,
                                            style = MaterialTheme.typography.bodySmall
                                        )

                                        Spacer(modifier = Modifier.height(12.dp))

                                        // Switch row (GPS Kısıtı Açık)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .toggleable(
                                                    value = branch.locationCheckEnabled, enabled = canEditLocation, role = Role.Switch,
                                                    onValueChange = { newValue ->
                                                        viewModel.updateBranchLocationCheck(
                                                            branchId = branch.id,
                                                            enabled = newValue,
                                                            onSuccess = { Toast.makeText(context, if (newValue) "GPS kontrolü açıldı" else "GPS kontrolü kapatıldı", Toast.LENGTH_SHORT).show() },
                                                            onError = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                                                        )
                                                    }
                                                )
                                                .semantics { contentDescription = "${branch.ad} GPS kısıtı" }
                                                .testTag("detail_branch_location_switch")
                                                .background(DarkBg.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                                .heightIn(min = 48.dp)
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("GPS Kısıtı Açık", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                                Text(
                                                    if (branch.locationCheckEnabled) "Vardiya açılışında mesafe kontrol edilir" else "Mesafe kontrolü devre dışı",
                                                    color = TextSecondary,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                            Switch(
                                                checked = branch.locationCheckEnabled,
                                                enabled = canEditLocation,
                                                onCheckedChange = null,
                                                colors = SwitchDefaults.colors(
                                                    checkedThumbColor = BrandOffWhite,
                                                    checkedTrackColor = StatusGreen,
                                                    uncheckedThumbColor = TextSecondary,
                                                    uncheckedTrackColor = DarkSurfaceSecondary
                                                ),
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(14.dp))

                                        // ŞUBE KONUMU & REVERSE GEOCODED ADRES GÖSTERİM KARTI
                                        BranchLocationAddressCard(branch = branch)

                                        Spacer(modifier = Modifier.height(14.dp))

                                        var radiusInput by remember(branch.radius) {
                                            mutableStateOf((branch.radius ?: 150.0).toInt().toString())
                                        }

                                        if (canEditLocation) {
                                            val locPermissionLauncher = rememberLauncherForActivityResult(
                                                ActivityResultContracts.RequestMultiplePermissions()
                                            ) { permissions ->
                                                val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
                                                val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
                                                if (fineGranted || coarseGranted) {
                                                    val radiusVal = radiusInput.toDoubleOrNull() ?: (branch.radius ?: 150.0)
                                                    LocationUtils.getCurrentLocation(
                                                        context = context,
                                                        onLocationObtained = { loc ->
                                                            coroutineScope.launch {
                                                                val resolved = try {
                                                                    LocationUtils.getAddressFromCoordinates(context, loc.latitude, loc.longitude)
                                                                } catch (e: Exception) { null }
                                                                viewModel.updateBranchLocation(
                                                                    branchId = branch.id,
                                                                    lat = loc.latitude,
                                                                    lng = loc.longitude,
                                                                    radius = radiusVal,
                                                                    address = resolved?.fullAddress,
                                                                    onSuccess = { Toast.makeText(context, "Şube konumu GPS ile güncellendi.", Toast.LENGTH_SHORT).show() },
                                                                    onError = { err -> Toast.makeText(context, err, Toast.LENGTH_LONG).show() }
                                                                )
                                                            }
                                                        },
                                                        onError = { err -> Toast.makeText(context, err, Toast.LENGTH_LONG).show() }
                                                    )
                                                } else {
                                                    Toast.makeText(context, "Konum izni verilmedi", Toast.LENGTH_SHORT).show()
                                                }
                                            }

                                            var isLocatingGpsBranch by remember { mutableStateOf(false) }

                                            // Main GPS Actions: 1. Haritadan Konum Seç, 2. Şu Anki Konumumu Kullan, 3. Manuel Giriş
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                // 1. [ Haritadan Konum Seç ] (Primary Action)
                                                Button(
                                                    onClick = { showMapLocationDialog = true },
                                                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                                                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.7f)),
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pick_from_map_button")
                                                ) {
                                                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp), tint = BrandGoldLight)
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text("Haritadan Konum Seç", color = BrandOffWhite, style = MaterialTheme.typography.labelLarge)
                                                }

                                                // 2. [ Şu Anki Konumumu Kullan ] (Real Device GPS)
                                                OutlinedButton(
                                                    onClick = {
                                                        ErrorUtils.safeUiAction(context, "Konum ayarlanamadı") {
                                                            val radiusVal = radiusInput.toDoubleOrNull() ?: (branch.radius ?: 150.0)
                                                            if (LocationUtils.hasLocationPermission(context)) {
                                                                isLocatingGpsBranch = true
                                                                LocationUtils.getCurrentLocation(
                                                                    context = context,
                                                                    onLocationObtained = { loc ->
                                                                        isLocatingGpsBranch = false
                                                                        coroutineScope.launch {
                                                                            val resolved = try {
                                                                                LocationUtils.getAddressFromCoordinates(context, loc.latitude, loc.longitude)
                                                                            } catch (e: Exception) { null }
                                                                            viewModel.updateBranchLocation(
                                                                                branchId = branch.id,
                                                                                lat = loc.latitude,
                                                                                lng = loc.longitude,
                                                                                radius = radiusVal,
                                                                                address = resolved?.fullAddress,
                                                                                locationCheckEnabled = true,
                                                                                onSuccess = { Toast.makeText(context, "Şube konumu gerçek cihaz GPS'i ile güncellendi.", Toast.LENGTH_SHORT).show() },
                                                                                onError = { err -> Toast.makeText(context, err, Toast.LENGTH_LONG).show() }
                                                                            )
                                                                        }
                                                                    },
                                                                    onError = { err ->
                                                                        isLocatingGpsBranch = false
                                                                        val msg = when (err) {
                                                                            "LOCATION_DISABLED" -> "Cihazın GPS/konum servisi kapalı. Lütfen ayarlardan açın."
                                                                            "PERMISSION_DENIED" -> "Konum izni verilmedi."
                                                                            else -> err
                                                                        }
                                                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                                    }
                                                                )
                                                            } else {
                                                                locPermissionLauncher.launch(
                                                                    arrayOf(
                                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    },
                                                    enabled = !isLocatingGpsBranch,
                                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = DarkSurfaceSecondary.copy(alpha = 0.35f)),
                                                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.4f)),
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("set_branch_location_button")
                                                ) {
                                                    if (isLocatingGpsBranch) {
                                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = BrandGold, strokeWidth = 2.dp)
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text("Gerçek GPS Konumu Alınıyor...", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                                    } else {
                                                        Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp), tint = BrandGoldLight)
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text("Şu Anki Konumumu Kullan", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(14.dp))

                                            // Secondary Settings: Radius + Manuel Giriş
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                OutlinedTextField(
                                                    value = radiusInput,
                                                    onValueChange = { radiusInput = it.filter { ch -> ch.isDigit() } },
                                                    label = { Text("Vardiya İzin Yarıçapı (m)") },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                                                    isError = radiusProblem(radiusInput) != null,
                                                    supportingText = radiusProblem(radiusInput)?.let { msg -> { Text(msg) } },
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedBorderColor = BrandGold,
                                                        focusedLabelColor = BrandGoldLight,
                                                        unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                                                    ),
                                                    modifier = Modifier.weight(1f).testTag("radius_input")
                                                )
                                                Button(
                                                    onClick = {
                                                        val rVal = radiusInput.toDoubleOrNull() ?: (branch.radius ?: 150.0)
                                                        val radiusMsg = radiusProblem(radiusInput)
                                                        if (radiusMsg != null) {
                                                            Toast.makeText(context, radiusMsg, Toast.LENGTH_SHORT).show()
                                                        } else if (branch.lat != null && branch.lng != null) {
                                                            viewModel.updateBranchLocation(
                                                                branchId = branch.id,
                                                                lat = branch.lat,
                                                                lng = branch.lng,
                                                                radius = rVal,
                                                                address = branch.address,
                                                                onSuccess = { Toast.makeText(context, "Yarıçap güncellendi.", Toast.LENGTH_SHORT).show() },
                                                                onError = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                                                            )
                                                        } else {
                                                            Toast.makeText(context, "Lütfen önce şube konumu belirleyin.", Toast.LENGTH_SHORT).show()
                                                        }
                                                    },
                                                    colors = dialogPrimaryButtonColors(),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.height(54.dp)
                                                ) {
                                                    Text("Kaydet", style = MaterialTheme.typography.labelLarge)
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(8.dp))

                                            // Manuel koordinat girişi ikincil seçenek
                                            OutlinedButton(
                                                onClick = { showManualLocationDialog = true },
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(0.7.dp, BorderColor.copy(alpha = 0.5f))
                                            ) {
                                                Icon(Icons.Default.EditLocation, contentDescription = null, modifier = Modifier.size(15.dp), tint = TextSecondary)
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Manuel Koordinat Girişi (İkincil)", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
                                            }
                                        } else {
                                            // Garson or Unauthorized Notice
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(DarkBg.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                                    .border(0.5.dp, StatusAmber.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Lock,
                                                    contentDescription = null,
                                                    tint = StatusAmber,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = if (currentUserRole == "garson") {
                                                        "Garson hesaplarının şube GPS konumunu değiştirme yetkisi yoktur."
                                                    } else {
                                                        "Bu şubenin konumunu yalnızca yetkili Şube Müdürü veya Admin değiştirebilir."
                                                    },
                                                    color = TextSecondary,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                        }
                                    }
                                }

                                // 3. API ANAHTARI
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(0.5.dp, BorderColor.copy(alpha = 0.35f))
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Default.Key, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(20.dp))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text("API Anahtarı", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            "QR menü entegrasyonu ve sunucu iletişimi için kullanılan gizli güvenlik anahtarı.",
                                            color = TextSecondary,
                                            style = MaterialTheme.typography.bodySmall
                                        )

                                        Spacer(modifier = Modifier.height(12.dp))

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(DarkBg.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // ŞÜPHELİ: apiKey 3 public depoda (license-server, anasite, qr-menu-suite) kullanılmıyor; private depolar doğrulanınca özellik silinecek.
                                            val maskedKey = remember(branch.apiKey, isApiKeyVisible) {
                                                if (isApiKeyVisible) branch.apiKey
                                                else "•".repeat(maxOf(16, branch.apiKey.length.coerceAtMost(24)))
                                            }

                                            Text(
                                                text = maskedKey,
                                                color = if (isApiKeyVisible) TealAccent else TextSecondary,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f).testTag("api_key_text")
                                            )

                                            IconButton(
                                                onClick = { isApiKeyVisible = !isApiKeyVisible },
                                                modifier = Modifier.size(48.dp).testTag("toggle_api_key_visibility")
                                            ) {
                                                Icon(
                                                    if (isApiKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                    contentDescription = if (isApiKeyVisible) "API anahtarını gizle" else "API anahtarını göster",
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }

                                            Spacer(modifier = Modifier.width(4.dp))

                                            IconButton(
                                                onClick = {
                                                    ErrorUtils.safeUiAction(context, "API Anahtarı kopyalanamadı") {
                                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        val clip = ClipData.newPlainText("API Key", branch.apiKey)
                                                        clipboard.setPrimaryClip(clip)
                                                        Toast.makeText(context, "API Anahtarı kopyalandı", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                modifier = Modifier.size(48.dp).testTag("copy_api_key_button")
                                            ) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = "API anahtarını kopyala", tint = TealPrimary, modifier = Modifier.size(18.dp))
                                            }

                                            Spacer(modifier = Modifier.width(4.dp))

                                            IconButton(
                                                onClick = { showRenewApiKeyDialog = true },
                                                modifier = Modifier.size(48.dp).testTag("renew_api_key_button")
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = "API anahtarını yenile", tint = BrandGoldLight, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }

                                // 3b. WEB SİTESİ (B2: eşleştirme, anahtar yenileme, sipariş akışı) — yalnız admin, bayrak arkasında
                                if (com.example.utils.FeatureFlags.SITE_PAIRING_ENABLED && currentUserRole == "admin") SitePairingCard(viewModel, branch)

                                // 3c. İŞLETME KODU (Faz D) — yalnız admin; yoksa atanır, varsa salt okunur
                                if (com.example.utils.FeatureFlags.ISLETME_KODU_ENABLED && currentUserRole == "admin") BusinessCodeCard(viewModel, branch)

                                // 4. ŞUBE DURUMU
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(0.5.dp, BorderColor.copy(alpha = 0.35f))
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                        val setBranchActive: (Boolean) -> Unit = { newStatus ->
                                            val apply = {
                                                viewModel.updateBranchActiveStatus(
                                                    branchId = branch.id,
                                                    aktif = newStatus,
                                                    onSuccess = {
                                                        Toast.makeText(context, if (newStatus) "Şube aktif edildi" else "Şube pasife alındı", Toast.LENGTH_SHORT).show()
                                                    },
                                                    onError = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                                                )
                                            }
                                            val c = ActiveToggle.branchConfirmation(branch.ad, newStatus)
                                            if (c == null) apply() else pendingConfirm = PendingConfirm(c.title, c.message, c.confirmLabel, "branch_deactivate", apply)
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .labeledSwitch("${branch.ad} şubesi aktif", branch.aktif, onChange = setBranchActive)
                                                .testTag("branch_active_switch"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
            Column(modifier = Modifier.weight(1f)) {
                                                Text("Şube Durumu", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = if (branch.aktif) "Şube aktif, operasyon ve servisler açık." else "Şube pasif, işlemler geçici olarak durduruldu.",
                                                    color = TextSecondary,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                            Switch(
                                                checked = branch.aktif,
                                                onCheckedChange = null,
                                                colors = SwitchDefaults.colors(
                                                    checkedThumbColor = BrandOffWhite,
                                                    checkedTrackColor = StatusGreen,
                                                    uncheckedThumbColor = TextSecondary,
                                                    uncheckedTrackColor = DarkSurfaceSecondary
                                                ),
                                            )
                                        }
                                    }
                                }

                                // 5. TEHLİKELİ BÖLGE — ŞUBEYİ SİL
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, StatusRed.copy(alpha = 0.4f))
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StatusRed, modifier = Modifier.size(20.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Tehlikeli Bölge", color = StatusRedText, style = MaterialTheme.typography.titleMedium)
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Bu işlem şubeyi ve şubeye bağlı tüm yönetim verilerini kalıcı olarak silecektir. Bu işlem geri alınamaz.",
                                            color = TextSecondary,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Button(
                                            onClick = { if (com.example.utils.FeatureFlags.BRANCH_DELETE_V2_ENABLED) showBranchDeleteV2 = true else showDeleteBranchDialog = true },
                                            colors = ButtonDefaults.buttonColors(containerColor = StatusRed, contentColor = BrandOffWhite),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("delete_branch_danger_button")
                                        ) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Şubeyi Sil", style = MaterialTheme.typography.labelLarge)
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

    // Edit Branch Dialog
    if (showEditBranchDialog && branch != null) {
        EditBranchDialog(
            branch = branch,
            viewModel = viewModel,
            onDismiss = { showEditBranchDialog = false }
        )
    }

    // User Password Management Dialog (Manager & Garson)
    selectedUserForPassword?.takeIf { com.example.utils.FeatureFlags.PASSWORD_UPDATE_ENABLED }?.let { u ->
        UserPasswordDialog(
            user = u,
            viewModel = viewModel,
            onDismiss = { selectedUserForPassword = null }
        )
    }

    // Edit User Dialog
    selectedUserForEdit?.let { u ->
        EditUserDialog(
            user = u,
            onConfirm = { newName, newRole ->
                viewModel.updateUserDetails(
                    uid = u.uid,
                    ad = newName,
                    rol = newRole,
                    onSuccess = {
                        selectedUserForEdit = null
                        Toast.makeText(context, "Kullanıcı güncellendi.", Toast.LENGTH_SHORT).show()
                    },
                    onError = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() },
                    eskiRol = u.rol,
                    // Yalnız USER_ADMIN_V2_ENABLED: açık vardiyada rol değişikliği onaylı ikinci çağrıyla.
                    onShiftWarning = { msg ->
                        pendingConfirm = PendingConfirm("Açık vardiya", "$msg Yine de rol değiştirilsin mi?", "Değiştir", "edit_role_shift") {
                            viewModel.changeStaffRole(u.uid, newRole, true) { r ->
                                if (r is com.example.utils.UserAdminApi.Basari) {
                                    selectedUserForEdit = null
                                    Toast.makeText(context, "Kullanıcı güncellendi.", Toast.LENGTH_SHORT).show()
                                } else Toast.makeText(context, (r as? com.example.utils.UserAdminApi.Hata)?.mesaj ?: (r as com.example.utils.UserAdminApi.VardiyaUyarisi).mesaj, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                )
            },
            onDismiss = { selectedUserForEdit = null }
        )
    }

    pendingConfirm?.let { pc ->
        ConfirmActionDialog(
            title = pc.title, message = pc.message, confirmLabel = pc.confirmLabel, tagPrefix = pc.tag,
            onConfirm = { pendingConfirm = null; pc.action() },
            onDismiss = { pendingConfirm = null }
        )
    }

    userToManage?.let { u ->
        KullaniciYonetDialog(
            user = u,
            viewModel = viewModel,
            isAdmin = currentUserRole == Roles.ADMIN,
            vardiyada = activeShifts.containsKey(u.uid),
            onSifre = if (com.example.utils.FeatureFlags.PASSWORD_UPDATE_ENABLED) ({ userToManage = null; selectedUserForPassword = u }) else null,
            onSil = { userToManage = null; userToFullDelete = u },
            onDismiss = { userToManage = null }
        )
    }

    userToFullDelete?.let { u ->
        TamSilmeDialog(user = u, viewModel = viewModel, onDismiss = { userToFullDelete = null })
    }

    if (createdPassword.birKezGoster) {
        SifreBirKezDialog(hesap = createdAccount, sifre = createdPassword.sifre, onKapat = { createdPassword = createdPassword.tuket(); createdAccount = "" })
    }

    // Confirm Delete User Dialog
    userToDelete?.let { u ->
        ConfirmDeleteUserDialog(
            user = u,
            onConfirm = {
                viewModel.deleteUser(
                    uid = u.uid,
                    onSuccess = {
                        userToDelete = null
                        Toast.makeText(context, "Kullanıcı silindi.", Toast.LENGTH_SHORT).show()
                    },
                    onError = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                )
            },
            onDismiss = { userToDelete = null }
        )
    }

    // Send Announcement Dialog (from Duyurular tab)
    if (showSendAnnouncementDialog && branch != null) {
        SendAnnouncementDialog(
            viewModel = viewModel,
            branchId = branch.id,
            onDismiss = { showSendAnnouncementDialog = false }
        )
    }

    // Add User Dialog
    if (showAddUserDialog) {
        val creatableRoles = Roles.creatableRoles(currentUserRole, com.example.utils.FeatureFlags.USE_CLOUD_USER_CREATE)
        val effectiveRol = userRol.takeIf { it in creatableRoles } ?: creatableRoles.firstOrNull() ?: Roles.GARSON
        AlertDialog(
            onDismissRequest = {
                ErrorUtils.safeUiAction(context) {
                    showAddUserDialog = false
                }
            },
            containerColor = DarkSurface,
            title = { Text("Kullanıcı Ekle", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                ) {
                    // Rol seçici (Düzenle penceresiyle ortak RoleSelector): yeni roller yalnızca USE_CLOUD_USER_CREATE açıkken görünür (Roles.creatableRoles).
                    RoleSelector(
                        roles = creatableRoles,
                        selected = effectiveRol,
                        onSelect = { picked -> ErrorUtils.safeUiAction(context) { userRol = picked } }
                    )

                    OutlinedTextField(
                        value = userAd,
                        onValueChange = { userAd = it },
                        label = { Text("Ad Soyad") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words, imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BrandGold,
                            focusedLabelColor = BrandGoldLight,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("dialog_user_ad_input")
                    )

                    OutlinedTextField(
                        value = userKullaniciAdi,
                        onValueChange = { userKullaniciAdi = it.lowercase().trim() },
                        label = { Text("Kullanıcı Adı") },
                        supportingText = { Text(com.example.utils.CredentialRules.USERNAME_HINT) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None, keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii, imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BrandGold,
                            focusedLabelColor = BrandGoldLight,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f),
                            focusedSupportingTextColor = TextSecondary,
                            unfocusedSupportingTextColor = TextSecondary
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("dialog_user_username_input")
                    )

                    OutlinedTextField(
                        value = userSifre,
                        onValueChange = { userSifre = it },
                        label = { Text("Şifre") },
                        supportingText = { Text(com.example.utils.CredentialRules.PASSWORD_HINT) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        visualTransformation = if (userSifreVisible) androidx.compose.ui.text.input.VisualTransformation.None
                            else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { userSifreVisible = !userSifreVisible }, modifier = Modifier.testTag("dialog_user_password_toggle")) {
                                Icon(
                                    if (userSifreVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (userSifreVisible) "Şifreyi gizle" else "Şifreyi göster",
                                    tint = TextSecondary
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BrandGold,
                            focusedLabelColor = BrandGoldLight,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f),
                            focusedSupportingTextColor = TextSecondary,
                            unfocusedSupportingTextColor = TextSecondary
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("dialog_user_password_input")
                    )
                    if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) {
                        SifreUretDugmesi(
                            onUret = { userSifre = com.example.utils.TekSeferlikSifre().uret().sifre; userSifreVisible = true },
                            tag = "dialog_user_generate_password"
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        ErrorUtils.safeUiAction(context, "Kullanıcı eklenemedi") {
                            val name = userAd.trim()
                            val username = userKullaniciAdi.trim()
                            val password = userSifre.trim()
                            if (name.isEmpty() || username.isEmpty() || password.isEmpty()) {
                                Toast.makeText(context, "Lütfen tüm alanları doldurun.", Toast.LENGTH_SHORT).show()
                                return@safeUiAction
                            }
                            if (userSaving) return@safeUiAction
                            userSaving = true
                            viewModel.addUser(
                                branchId = branchId,
                                ad = name,
                                kullaniciAdi = username,
                                sifre = password,
                                rol = effectiveRol,
                                onSuccess = {
                                    userSaving = false
                                    showAddUserDialog = false
                                    Toast.makeText(context, "Kullanıcı başarıyla oluşturuldu.", Toast.LENGTH_SHORT).show()
                                    if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) {
                                        createdAccount = com.example.utils.IsletmeKodu.kartEtiketi(username, branch?.isletmeKodu)
                                        createdPassword = com.example.utils.TekSeferlikSifre(sifre = password, tekrar = password).kaydet()
                                        userSifre = ""
                                    }
                                },
                                onError = {
                                    userSaving = false
                                    Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                                }
                            )
                        }
                    },
                    enabled = !userSaving,
                    colors = dialogPrimaryButtonColors()
                ) {
                    Text(if (userSaving) "Oluşturuluyor…" else "Oluştur", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    ErrorUtils.safeUiAction(context) {
                        showAddUserDialog = false
                    }
                }) {
                    Text("Vazgeç", color = TextSecondary)
                }
            }
        )
    }

    // Confirm Delete Branch Dialog
    if (showDeleteBranchDialog && branch != null) {
        ConfirmDeleteBranchDialog(
            branch = branch,
            userCount = branchUsers.size,
            onConfirm = {
                viewModel.deleteBranch(
                    branchId = branch.id,
                    onSuccess = {
                        showDeleteBranchDialog = false
                        Toast.makeText(context, "Şube başarıyla silindi.", Toast.LENGTH_SHORT).show()
                        onBackClick()
                    },
                    onError = { err ->
                        showDeleteBranchDialog = false
                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                    }
                )
            },
            onDismiss = { showDeleteBranchDialog = false }
        )
    }

    // Confirm Renew API Key Dialog
    if (showRenewApiKeyDialog && branch != null) {
        ConfirmRenewApiKeyDialog(
            onConfirm = {
                viewModel.renewApiKey(
                    branchId = branch.id,
                    onSuccess = {
                        showRenewApiKeyDialog = false
                        Toast.makeText(context, "API anahtarı yenilendi.", Toast.LENGTH_SHORT).show()
                    },
                    onError = { err ->
                        showRenewApiKeyDialog = false
                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                    }
                )
            },
            onDismiss = { showRenewApiKeyDialog = false }
        )
    }

    // Map Location Picker Dialog
    if (showMapLocationDialog && branch != null) {
        MapLocationPickerDialog(
            initialLat = branch.lat,
            initialLng = branch.lng,
            onConfirm = { lat, lng, address ->
                val rVal = branch.radius ?: 150.0
                viewModel.updateBranchLocation(
                    branchId = branch.id,
                    lat = lat,
                    lng = lng,
                    radius = rVal,
                    address = address,
                    locationCheckEnabled = true,
                    onSuccess = {
                        showMapLocationDialog = false
                        Toast.makeText(context, "Şube konumu güncellendi.", Toast.LENGTH_SHORT).show()
                    },
                    onError = { err ->
                        showMapLocationDialog = false
                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                    }
                )
            },
            onDismiss = { showMapLocationDialog = false }
        )
    }

    // Manual Location Dialog
    if (showManualLocationDialog && branch != null) {
        ManualLocationDialog(
            initialLat = branch.lat,
            initialLng = branch.lng,
            initialRadius = branch.radius,
            onConfirm = { lat, lng, radius ->
                coroutineScope.launch {
                    val resolved = try {
                        LocationUtils.getAddressFromCoordinates(context, lat, lng)
                    } catch (e: Exception) { null }
                    viewModel.updateBranchLocation(
                        branchId = branch.id,
                        lat = lat,
                        lng = lng,
                        radius = radius,
                        address = resolved?.fullAddress,
                        onSuccess = {
                            showManualLocationDialog = false
                            Toast.makeText(context, "Konum güncellendi.", Toast.LENGTH_SHORT).show()
                        },
                        onError = { err ->
                            showManualLocationDialog = false
                            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onDismiss = { showManualLocationDialog = false }
        )
    }
}

@Composable
fun SetBranchLocationDialog(
    viewModel: AppViewModel,
    branchId: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currentBranch by viewModel.currentBranch.collectAsStateWithLifecycle()
    val currentUserRole by viewModel.userRole.collectAsStateWithLifecycle()
    val currentUserBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val isAuthorized = currentUserRole == "admin" || (currentUserRole == "mudur" && (currentUserBranchId == branchId || currentUserBranchId.isBlank()))
    val coroutineScope = rememberCoroutineScope()

    var showMapPicker by remember { mutableStateOf(false) }
    var showManualInput by remember { mutableStateOf(false) }
    var radiusInput by remember(currentBranch?.radius) {
        mutableStateOf((currentBranch?.radius ?: 150.0).toInt().toString())
    }

    val locPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
        if (fineGranted || coarseGranted) {
            val radiusVal = radiusInput.toDoubleOrNull() ?: 150.0
            LocationUtils.getCurrentLocation(
                context = context,
                onLocationObtained = { loc ->
                    coroutineScope.launch {
                        val resolved = try {
                            LocationUtils.getAddressFromCoordinates(context, loc.latitude, loc.longitude)
                        } catch (e: Exception) { null }
                        viewModel.updateBranchLocation(
                            branchId = branchId,
                            lat = loc.latitude,
                            lng = loc.longitude,
                            radius = radiusVal,
                            address = resolved?.fullAddress,
                            onSuccess = {
                                Toast.makeText(context, "Konum güncellendi", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            },
                            onError = { err -> Toast.makeText(context, err, Toast.LENGTH_LONG).show() }
                        )
                    }
                },
                onError = { err -> Toast.makeText(context, err, Toast.LENGTH_LONG).show() }
            )
        } else {
            Toast.makeText(context, "Konum izni verilmedi", Toast.LENGTH_SHORT).show()
        }
    }

    if (showMapPicker) {
        MapLocationPickerDialog(
            initialLat = currentBranch?.lat,
            initialLng = currentBranch?.lng,
            onConfirm = { lat, lng, address ->
                val radiusVal = radiusInput.toDoubleOrNull() ?: 150.0
                viewModel.updateBranchLocation(
                    branchId = branchId,
                    lat = lat,
                    lng = lng,
                    radius = radiusVal,
                    address = address,
                    locationCheckEnabled = true,
                    onSuccess = {
                        showMapPicker = false
                        Toast.makeText(context, "Şube konumu güncellendi", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    },
                    onError = { err ->
                        showMapPicker = false
                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                    }
                )
            },
            onDismiss = { showMapPicker = false }
        )
    }

    if (showManualInput) {
        ManualLocationDialog(
            initialLat = currentBranch?.lat,
            initialLng = currentBranch?.lng,
            initialRadius = currentBranch?.radius,
            onConfirm = { lat, lng, radius ->
                coroutineScope.launch {
                    val resolved = try {
                        LocationUtils.getAddressFromCoordinates(context, lat, lng)
                    } catch (e: Exception) { null }
                    viewModel.updateBranchLocation(
                        branchId = branchId,
                        lat = lat,
                        lng = lng,
                        radius = radius,
                        address = resolved?.fullAddress,
                        onSuccess = {
                            showManualInput = false
                            Toast.makeText(context, "Konum kaydedildi", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        onError = { err ->
                            showManualInput = false
                            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onDismiss = { showManualInput = false }
        )
    }

    AlertDialog(
        onDismissRequest = {
            ErrorUtils.safeUiAction(context) {
                onDismiss()
            }
        },
        containerColor = DarkSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = BrandGoldLight)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Şube Konumu & GPS Ayarı", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (currentBranch != null) {
                    BranchLocationAddressCard(branch = currentBranch!!)
                }

                if (isAuthorized) {
                    OutlinedTextField(
                        value = radiusInput,
                        onValueChange = { radiusInput = it.filter { char -> char.isDigit() } },
                        label = { Text("Vardiya İzin Yarıçapı (Metre)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        isError = radiusProblem(radiusInput) != null,
                        supportingText = radiusProblem(radiusInput)?.let { msg -> { Text(msg) } },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BrandGold,
                            focusedLabelColor = BrandGoldLight,
                            unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("manager_radius_input")
                    )

                    var isLocatingGpsManager by remember { mutableStateOf(false) }

                    // 1. [ Haritadan Konum Seç ] (Primary Action)
                    Button(
                        onClick = { showMapPicker = true },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                        border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("manager_pick_map_button")
                    ) {
                        Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp), tint = BrandGoldLight)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Haritadan Konum Seç", color = BrandOffWhite, style = MaterialTheme.typography.labelLarge)
                    }

                    // 2. [ Şu Anki Konumumu Kullan ] (Real Device GPS)
                    OutlinedButton(
                        onClick = {
                            ErrorUtils.safeUiAction(context, "Konum kaydedilemedi") {
                                val radiusVal = radiusInput.toDoubleOrNull() ?: 150.0
                                if (LocationUtils.hasLocationPermission(context)) {
                                    isLocatingGpsManager = true
                                    LocationUtils.getCurrentLocation(
                                        context = context,
                                        onLocationObtained = { loc ->
                                            isLocatingGpsManager = false
                                            coroutineScope.launch {
                                                val resolved = try {
                                                    LocationUtils.getAddressFromCoordinates(context, loc.latitude, loc.longitude)
                                                } catch (e: Exception) { null }
                                                viewModel.updateBranchLocation(
                                                    branchId = branchId,
                                                    lat = loc.latitude,
                                                    lng = loc.longitude,
                                                    radius = radiusVal,
                                                    address = resolved?.fullAddress,
                                                    locationCheckEnabled = true,
                                                    onSuccess = {
                                                        Toast.makeText(context, "Şube konumu gerçek cihaz GPS'i ile ayarlandı.", Toast.LENGTH_SHORT).show()
                                                        onDismiss()
                                                    },
                                                    onError = { err -> Toast.makeText(context, err, Toast.LENGTH_LONG).show() }
                                                )
                                            }
                                        },
                                        onError = { err ->
                                            isLocatingGpsManager = false
                                            val msg = when (err) {
                                                "LOCATION_DISABLED" -> "Cihazın GPS/konum servisi kapalı. Lütfen açın."
                                                "PERMISSION_DENIED" -> "Konum izni verilmedi."
                                                else -> err
                                            }
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    )
                                } else {
                                    locPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            }
                        },
                        enabled = !isLocatingGpsManager,
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = DarkSurfaceSecondary.copy(alpha = 0.35f)),
                        border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("manager_set_location_confirm_button")
                    ) {
                        if (isLocatingGpsManager) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = BrandGold, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Gerçek GPS Konumu Alınıyor...", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        } else {
                            Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp), tint = BrandGoldLight)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Şu Anki Konumumu Kullan", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        }
                    }

                    OutlinedButton(
                        onClick = { showManualInput = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.7.dp, BorderColor.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.EditLocation, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextSecondary)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Manuel Koordinat Girişi (İkincil)", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(DarkBg.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .border(0.5.dp, StatusAmber.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = StatusAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (currentUserRole == "garson") {
                                "Garson hesaplarının şube GPS konumunu değiştirme yetkisi yoktur."
                            } else {
                                "Bu şubenin konumunu yalnızca yetkili Şube Müdürü veya Admin değiştirebilir."
                            },
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = {
                ErrorUtils.safeUiAction(context) {
                    onDismiss()
                }
            }) {
                Text("Kapat", color = TextSecondary)
            }
        }
    )
}


/** [BranchDetailScreen] onay bekleyen eylem (pasife alma, duyuru silme). */
private class PendingConfirm(
    val title: String, val message: String, val confirmLabel: String, val tag: String, val action: () -> Unit
)


/**
 * Vardiya izin yarıçapı girdisi için kullanıcıya gösterilecek sorun; geçerliyse null.
 * Boş / 0 / aşırı küçük (<20 m) değer GPS kısıtını fiilen kullanılamaz kılar, aşırı büyük (>5000 m) değer kısıtı anlamsızlaştırır.
 */
internal fun radiusProblem(input: String): String? {
    val v = input.toIntOrNull() ?: return "Yarıçap girin (metre)."
    return when {
        v < 20 -> "En az 20 m olmalı."
        v > 5000 -> "En fazla 5000 m olabilir."
        else -> null
    }
}


/** Şube detayı üst çubuğu eylemleri: yalnız simge (başlığı sıkıştırmaz), her biri 48dp ve contentDescription'lı. */
@Composable
fun BranchDetailTopBarActions(showMenuButton: Boolean, onStations: () -> Unit, onMenu: () -> Unit) {
    if (showMenuButton) {
        IconButton(onClick = onStations, modifier = Modifier.size(48.dp).testTag("branch_stations_button")) {
            Icon(Icons.Default.Kitchen, contentDescription = "İstasyonlar", tint = BrandGold)
        }
        IconButton(onClick = onMenu, modifier = Modifier.size(48.dp).testTag("branch_menu_button")) {
            Icon(Icons.Default.RestaurantMenu, contentDescription = "Menü", tint = BrandGold)
        }
    }
}
