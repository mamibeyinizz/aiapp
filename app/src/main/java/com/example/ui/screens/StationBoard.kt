package com.example.ui

import com.example.ui.screenHeading
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Ticket
import com.example.ui.theme.*
import com.example.utils.FeatureFlags
import com.example.utils.HazirWindow
import com.example.utils.QrTicket
import com.example.utils.TicketLineText
import com.example.utils.LiveCalls
import com.example.utils.SoundSettingsManager
import com.example.utils.StationAction
import com.example.utils.StationActions
import com.example.utils.TicketUrgency
import com.example.utils.TicketStatus
import com.example.utils.UrgencyLevel
import com.example.viewmodel.AppViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// --- F3: İstasyon ekranı (mutfak/bar; müdür/admin "istasyon seç" ile aynı bileşen; F4 panosu da bunu kullanır) ---

private const val WIDE_BREAKPOINT_DP = 600

/**
 * Tek istasyonun canlı panosu. Dinleyiciler yalnızca ekran ÖN PLANDAYKEN açıktır (ON_START/ON_STOP);
 * ekran açık kalır (yalnızca bu ekran görünürken). [branchId] ve [istasyon] açıkça verilir.
 */
@Composable
fun StationBoardScreen(viewModel: AppViewModel, branchId: String, istasyon: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val boards by viewModel.stationBoards.collectAsStateWithLifecycle()
    val board = boards[istasyon]
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var banner by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // (metin, hata mı)

    // Ekran açık kalır — yalnızca bu bileşen kompozisyondayken.
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Dinleyiciler: ön plana dönüşte yeniden kurulur (taban lastSeenCreatedAt → kaçan fişler TEK uyarı).
    DisposableEffect(lifecycleOwner, branchId, istasyon) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.openStation(branchId, istasyon)
                Lifecycle.Event.ON_STOP -> viewModel.closeStation(branchId, istasyon)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.closeStation(branchId, istasyon)
        }
    }

    val active = board?.active.orEmpty()
    // TEK zamanlayıcı (ekran başına): ilk dakikada 1 sn, sonra 30 sn. `now` yalnızca kart düzeyinde okunur
    // (ekran/liste gövdesinde okunmaz → liste her tikte yeniden çizilmez).
    val now = rememberBoardClock(active.maxOfOrNull { it.createdAt?.toDate()?.time ?: 0L }?.takeIf { it > 0L })
    // Hazır sorgusu 15 dk'da bir yeni sınırla yeniden kurulur.
    LaunchedEffect(branchId, istasyon) { while (true) { delay(HazirWindow.REQUERY_MS); viewModel.restartReady(branchId, istasyon) } }
    // F8: bu ekran kompozisyondayken yeni fiş FCM bildirimi ön planda bastırılır (uygulama içi ses çalıyor).
    RegisterInAppTicketSound(com.example.utils.TicketPush.TYPE_NEW)
    // Yeni fiş(ler): TEK ses + "N yeni fiş".
    LaunchedEffect(istasyon) {
        viewModel.stationAlerts.collect { (ist, n) ->
            if (ist != istasyon) return@collect
            SoundSettingsManager.playTicketAlert(context)
            banner = "$n yeni fiş" to false
        }
    }
    LaunchedEffect(banner) { if (banner != null) { delay(6000); banner = null } }

    val onFail: (String) -> Unit = { banner = it to true }
    val onAction: (Ticket, StationAction) -> Unit = { t, a ->
        viewModel.stationAction(t.id, a, onFail)
        if (a == StationAction.HAZIR) {
            scope.launch {
                // 5 sn "Geri al" (Short=4 sn olduğundan elle süre).
                val timer = launch { delay(StationActions.UNDO_VISIBLE_MS); snackbar.currentSnackbarData?.dismiss() }
                val r = snackbar.showSnackbar("${t.masaAd} hazır", actionLabel = "Geri al", duration = SnackbarDuration.Indefinite)
                timer.cancel()
                if (r == SnackbarResult.ActionPerformed) viewModel.stationUndo(t.id, onFail)
            }
        }
    }

    // Hazır penceresi süzgeci: derivedStateOf → liste yalnızca bir fiş pencereden çıkınca/girince değişir.
    val ready by remember(board?.ready) {
        derivedStateOf { board?.ready.orEmpty().filter { HazirWindow.visible(it.hazirAt?.toDate()?.time, now.value) } }
    }

    // F6: "Fişler / Menü" (Menü: kendi istasyonunun ürünleri için tükendi anahtarı). Fiş dinleyicileri açık kalır.
    var showMenu by rememberSaveable { mutableStateOf(false) }

    Box(modifier.fillMaxSize().background(DarkBg)) {
        Column(Modifier.fillMaxSize()) {
            banner?.let { (text, isError) -> BannerStrip(text, isError) }
            if (FeatureFlags.ORDERS_ENABLED) PushPermissionStrip()
            if (FeatureFlags.ORDERS_ENABLED) {
                FilterButtonRow(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    FilterTabButton("Fişler", !showMenu, { showMenu = false }, "station_view_tickets")
                    FilterTabButton("Menü", showMenu, { showMenu = true }, "station_view_menu")
                }
            }
            when {
                showMenu -> StationMenuPanel(viewModel, branchId, istasyon, Modifier.weight(1f))
                board == null || !board.loaded -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val newOnes = active.filter { it.durum == TicketStatus.YENI }
                    val cooking = active.filter { it.durum == TicketStatus.HAZIRLANIYOR }
                    if (maxWidth >= WIDE_BREAKPOINT_DP.dp) {
                        Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BoardColumn("Yeni", newOnes, istasyon, now, onAction, Modifier.weight(1f))
                            BoardColumn("Hazırlanıyor", cooking, istasyon, now, onAction, Modifier.weight(1f))
                            BoardColumn("Hazır", ready, istasyon, now, onAction, Modifier.weight(0.8f))
                        }
                    } else {
                        var tab by rememberSaveable { mutableIntStateOf(0) }
                        val lists = listOf("Yeni" to newOnes, "Hazırlanıyor" to cooking, "Hazır" to ready)
                        Column(Modifier.fillMaxSize()) {
                            FilterButtonRow(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                lists.forEachIndexed { i, (title, l) ->
                                    FilterTabButton("$title (${l.size})", tab == i, { tab = i }, "station_tab_$i")
                                }
                            }
                            TicketList(lists[tab].second, lists[tab].first == "Hazır", istasyon, now, onAction, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun BannerStrip(text: String, isError: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (isError) BrandOffWhite else DarkBg,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isError) StatusRed else BrandGold)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = text }
            .testTag("station_banner")
    )
}

@Composable
private fun BoardColumn(
    title: String, tickets: List<Ticket>, istasyon: String, now: State<Long>,
    onAction: (Ticket, StationAction) -> Unit, modifier: Modifier
) {
    Column(modifier.fillMaxHeight()) {
        Text(
            "$title (${tickets.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        )
        TicketList(tickets, title == "Hazır", istasyon, now, onAction, Modifier.weight(1f))
    }
}

@Composable
private fun TicketList(
    tickets: List<Ticket>, readOnly: Boolean, istasyon: String, now: State<Long>,
    onAction: (Ticket, StationAction) -> Unit, modifier: Modifier = Modifier
) {
    if (tickets.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(24.dp), Alignment.TopCenter) {
            Text("Fiş yok", style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
        }
        return
    }
    LazyColumn(
        modifier = modifier.testTag("station_list"),
        contentPadding = PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(tickets, key = { it.id }) { t -> StationTicketCard(t, istasyon, now, readOnly, onAction) }
    }
}

@Composable
fun StationTicketCard(
    ticket: Ticket, istasyon: String, now: State<Long>, readOnly: Boolean,
    onAction: (Ticket, StationAction) -> Unit,
    /** F4 panosu: salt okunur kartta da aciliyet rengi (hazır fiş için 5/10 dk teslim eşiği). */
    showUrgency: Boolean = !readOnly
) {
    val nowMs = now.value // YALNIZCA bu kartta okunur
    val created = ticket.createdAt?.toDate()?.time
    val waitMs = if (created != null) (nowMs - created).coerceAtLeast(0L) else 0L
    val level = if (!showUrgency) UrgencyLevel.NORMAL else TicketUrgency.level(ticket, nowMs)
    val borderColor = when (level) {
        UrgencyLevel.URGENT -> StatusRed
        UrgencyLevel.ATTENTION -> StatusAmber
        UrgencyLevel.NORMAL -> BorderColor
    }
    val levelText = when (level) {
        UrgencyLevel.URGENT -> "Gecikti"
        UrgencyLevel.ATTENTION -> "Dikkat"
        UrgencyLevel.NORMAL -> ""
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(if (level == UrgencyLevel.NORMAL) 1.dp else 3.dp, borderColor),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("station_ticket_${ticket.id}")
            .semantics { if (levelText.isNotEmpty()) stateDescription = levelText }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ticket.masaAd, style = MaterialTheme.typography.headlineSmall, color = TextPrimary, modifier = Modifier.weight(1f))
                if (QrTicket.isQr(ticket.kaynak)) {
                    Text(
                        "QR", style = MaterialTheme.typography.labelMedium, color = DarkBg,
                        modifier = Modifier.padding(end = 8.dp).background(BrandGold, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp).testTag("station_qr_${ticket.id}")
                            .semantics { contentDescription = "QR menüden gelen sipariş" }
                    )
                }
                Text(
                    (if (created != null) LiveCalls.formatWaitBadge(waitMs) else "—") + if (levelText.isNotEmpty()) " · $levelText" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = when (level) { UrgencyLevel.URGENT -> StatusRedText; UrgencyLevel.ATTENTION -> StatusAmber; else -> TextSecondary }
                )
            }
            if (ticket.musteriNotu.isNotBlank()) {
                Text(
                    "Müşteri notu: ${ticket.musteriNotu}", style = MaterialTheme.typography.bodyLarge, color = BrandGoldLight,
                    modifier = Modifier.fillMaxWidth().background(DarkSurfaceSecondary, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp).testTag("station_musteri_notu_${ticket.id}")
                )
            }
            ticket.kalemler.forEach { k ->
                val warn = QrTicket.warningLabel(k.uyari)
                if (warn != null) {
                    Text(
                        "⚠ $warn: ${TicketLineText.title(k)}", style = MaterialTheme.typography.bodyLarge, color = TextPrimary,
                        modifier = Modifier.fillMaxWidth().background(StatusRed, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp).testTag("station_uyari_${ticket.id}_${k.itemId}")
                            .semantics { contentDescription = QrTicket.warningDescription(k.ad, k.uyari) ?: "" }
                    )
                } else {
                    Text(TicketLineText.title(k), style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                }
                // F5c: ekstralar mutfakta kaçmasın diye ayrı, vurgulu satır.
                TicketLineText.extras(k.ekstraAdlar)?.let { ex ->
                    Text(
                        ex, style = MaterialTheme.typography.bodyLarge, color = BrandGold,
                        modifier = Modifier.background(DarkSurfaceSecondary, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("station_ekstra_${ticket.id}_${k.itemId}")
                    )
                }
                if (k.not.isNotBlank()) {
                    Text(
                        "Not: ${k.not}", style = MaterialTheme.typography.bodyLarge, color = BrandGoldLight,
                        modifier = Modifier.background(DarkSurfaceSecondary, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                "Oluşturan: ${ticket.olusturanAd.ifBlank { "—" }}" + if (ticket.hasPendingWrites) " · Gönderiliyor…" else "",
                style = MaterialTheme.typography.bodySmall, color = TextSecondary,
                modifier = Modifier.testTag(if (ticket.hasPendingWrites) "station_pending_${ticket.id}" else "station_meta_${ticket.id}")
            )
            if (!readOnly) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StationActions.available(istasyon, ticket.durum).forEach { a ->
                        val primary = a == StationAction.HAZIR
                        Button(
                            onClick = { onAction(ticket, a) },
                            enabled = !ticket.hasPendingWrites, // aynı fişe art arda dokunma
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (primary) BrandGold else BrandGreenHover,
                                contentColor = if (primary) DarkBg else BrandOffWhite
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp).testTag("station_${a.name.lowercase()}_${ticket.id}")
                        ) { Text(if (primary) "Hazır" else "Onayla", style = MaterialTheme.typography.labelLarge) }
                    }
                }
            }
        }
    }
}

/**
 * Müdür/admin: istasyon seç + aynı pano. Eylemleri yapanUid olarak kendi uid'leriyle kaydedilir.
 * [fixedBranchId] müdürde kendi şubesi, adminde seçilen şube.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationPickerScreen(viewModel: AppViewModel, fixedBranchId: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    var istasyon by rememberSaveable { mutableStateOf("mutfak") }
    BackHandler { onBack() }
    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("İstasyonlar", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(), color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("stations_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        },
        containerColor = DarkBg
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            FilterButtonRow(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                listOf("mutfak", "bar").forEach { s ->
                    FilterTabButton(TicketStatus.istasyonLabel(s), istasyon == s, { istasyon = s }, "station_pick_$s")
                }
            }
            key(fixedBranchId, istasyon) {
                StationBoardScreen(viewModel, fixedBranchId, istasyon, Modifier.weight(1f))
            }
        }
    }
}
