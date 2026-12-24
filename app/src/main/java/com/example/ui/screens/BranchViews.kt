package com.example.ui

import com.example.ui.screenHeading
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Kitchen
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
import com.example.ui.rememberMinuteClock
import com.example.ui.theme.*
import com.example.utils.BranchWindow
import com.example.utils.KomiQueue
import com.example.utils.LiveCalls
import com.example.utils.ManagerBoard
import com.example.utils.PendingQrOrder
import com.example.utils.QrTicket
import com.example.utils.TicketLineText
import com.example.utils.SoundSettingsManager
import com.example.utils.StationActions
import com.example.utils.TableSummaries
import com.example.utils.TableSummary
import com.example.utils.TicketStatus
import com.example.utils.TicketUrgency
import com.example.utils.UrgencyLevel
import com.example.viewmodel.AppViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.ui.components.okunurGenislik

// --- F4: komi ekranı, masa görünümü, müdür panosu (FeatureFlags.ORDERS_ENABLED arkasında) ---

/** Şube fişleri dinleyicisi: yalnızca bileşen kompozisyondayken VE ön plandayken (ON_START/ON_STOP); 15 dk'da pencere yenilenir. */
@Composable
private fun BranchTicketsEffect(
    viewModel: AppViewModel, branchId: String, detectReady: Boolean, withPendingQr: Boolean = false, withOpenOrders: Boolean = false
) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, branchId, detectReady, withPendingQr, withOpenOrders) {
        val close = { viewModel.closeBranchTickets(); viewModel.closePendingQr(); viewModel.closeOpenOrders() }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.openBranchTickets(branchId, detectReady)
                    if (withPendingQr) viewModel.openPendingQr(branchId)
                    if (withOpenOrders) viewModel.openOpenOrders(branchId)
                }
                Lifecycle.Event.ON_STOP -> close()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); close() }
    }
    LaunchedEffect(branchId, detectReady, withPendingQr) {
        while (true) {
            delay(BranchWindow.REQUERY_MS)
            viewModel.restartBranchTickets(branchId)
            if (withPendingQr) { viewModel.closePendingQr(); viewModel.openPendingQr(branchId) }
        }
    }
}

/** "Teslim edildi" + 5 sn "Geri al" snackbar'ı. Hata mesajı [onError]. */
@Composable
private fun rememberDeliver(viewModel: AppViewModel, snackbar: SnackbarHostState, onError: (String) -> Unit): (Ticket) -> Unit {
    val scope = rememberCoroutineScope()
    return { t ->
        viewModel.deliverTicket(t.id, onError)
        scope.launch {
            val timer = launch { delay(StationActions.UNDO_VISIBLE_MS); snackbar.currentSnackbarData?.dismiss() }
            val r = snackbar.showSnackbar("${t.masaAd} teslim edildi", actionLabel = "Geri al", duration = SnackbarDuration.Indefinite)
            timer.cancel()
            if (r == SnackbarResult.ActionPerformed) viewModel.undoDeliver(t.id, onError)
        }
    }
}

@Composable
private fun ErrorStrip(text: String, tag: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = BrandOffWhite,
        modifier = Modifier.fillMaxWidth().background(StatusRed).padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = text }.testTag(tag)
    )
}

@Composable
private fun InfoStrip(text: String, tag: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = DarkBg,
        modifier = Modifier.fillMaxWidth().background(StatusAmber).padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = text }.testTag(tag)
    )
}

private fun urgencyColor(l: UrgencyLevel) = when (l) {
    UrgencyLevel.URGENT -> StatusRed
    UrgencyLevel.ATTENTION -> StatusAmber
    UrgencyLevel.NORMAL -> BorderColor
}

private fun urgencyWord(l: UrgencyLevel) = when (l) {
    UrgencyLevel.URGENT -> "Gecikti"
    UrgencyLevel.ATTENTION -> "Dikkat"
    UrgencyLevel.NORMAL -> ""
}

/** Komi/masa kartı: masa büyük, kalemler (uyarılı satır kırmızı + metin), hazırsa 56dp "Teslim edildi". */
@Composable
fun DeliverTicketCard(ticket: Ticket, now: State<Long>, onDeliver: (Ticket) -> Unit) {
    val nowMs = now.value
    val level = TicketUrgency.level(ticket, nowMs)
    val word = urgencyWord(level)
    val wait = LiveCalls.formatWaitBadge(KomiQueue.waitMs(ticket, nowMs))
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(if (level == UrgencyLevel.NORMAL) 1.dp else 3.dp, urgencyColor(level)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("deliver_ticket_${ticket.id}")
            .semantics { if (word.isNotEmpty()) stateDescription = word }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${ticket.masaAd} · ${TicketStatus.istasyonLabel(ticket.istasyon)}",
                    style = MaterialTheme.typography.headlineMedium, color = TextPrimary, modifier = Modifier.weight(1f)
                )
                if (QrTicket.isQr(ticket.kaynak)) {
                    Text(
                        "QR", style = MaterialTheme.typography.labelMedium, color = DarkBg,
                        modifier = Modifier.padding(end = 8.dp).background(BrandGold, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp).semantics { contentDescription = "QR menüden gelen sipariş" }
                    )
                }
                Text(
                    if (ticket.durum == TicketStatus.HAZIR) "$wait" + if (word.isNotEmpty()) " · $word" else ""
                    else TicketStatus.label(ticket.durum),
                    style = MaterialTheme.typography.labelMedium,
                    color = when (level) { UrgencyLevel.URGENT -> StatusRedText; UrgencyLevel.ATTENTION -> StatusAmber; else -> TextSecondary }
                )
            }
            if (ticket.musteriNotu.isNotBlank()) {
                Text("Müşteri notu: ${ticket.musteriNotu}", style = MaterialTheme.typography.bodyLarge, color = BrandGoldLight)
            }
            ticket.kalemler.forEach { k ->
                val warn = QrTicket.warningLabel(k.uyari)
                Text(
                    (if (warn != null) "⚠ $warn: " else "") + TicketLineText.title(k) + if (k.not.isNotBlank()) " — ${k.not}" else "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (warn != null) StatusRedText else TextPrimary,
                    modifier = if (warn != null) Modifier.semantics { contentDescription = QrTicket.warningDescription(k.ad, k.uyari) ?: "" } else Modifier
                )
                TicketLineText.extras(k.ekstraAdlar)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = BrandGold) }
            }
            Text(
                (if (ticket.olusturanAd.isNotBlank()) "Oluşturan: ${ticket.olusturanAd}" else "") +
                    if (ticket.hasPendingWrites) " · Gönderiliyor…" else "",
                style = MaterialTheme.typography.bodySmall, color = TextSecondary
            )
            if (ticket.durum == TicketStatus.HAZIR) {
                Button(
                    onClick = { onDeliver(ticket) },
                    enabled = !ticket.hasPendingWrites,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = DarkBg),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("deliver_btn_${ticket.id}")
                ) { Text("Teslim edildi", style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

// ───────── A) Komi ─────────

@Composable
fun KomiScreen(viewModel: AppViewModel, branchId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = LocalView.current
    val board by viewModel.branchBoard.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var banner by remember { mutableStateOf<String?>(null) }
    var alert by remember { mutableStateOf<String?>(null) }
    val now = rememberMinuteClock()

    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    BranchTicketsEffect(viewModel, branchId, detectReady = true)
    RegisterInAppTicketSound(com.example.utils.TicketPush.TYPE_READY)
    LaunchedEffect(Unit) {
        viewModel.komiAlerts.collect { text -> SoundSettingsManager.playTicketAlert(context); alert = text }
    }
    LaunchedEffect(alert) { if (alert != null) { delay(6000); alert = null } }
    LaunchedEffect(banner) { if (banner != null) { delay(6000); banner = null } }
    val deliver = rememberDeliver(viewModel, snackbar) { banner = it }

    val queue = remember(board.tickets) { KomiQueue.order(board.tickets) }
    Box(modifier.fillMaxSize().background(DarkBg)) {
        Column(Modifier.fillMaxSize()) {
            PushPermissionStrip()
            banner?.let { ErrorStrip(it, "komi_banner") }
            alert?.let { InfoStrip(it, "komi_alert") }
            if (board.truncated) InfoStrip("Liste kısaldı: en eski fişler görünmeyebilir.", "komi_truncated")
            when {
                !board.loaded -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
                queue.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.TopCenter) {
                    Text("Teslim bekleyen fiş yok", style = MaterialTheme.typography.bodyLarge, color = TextSecondary,
                        modifier = Modifier.testTag("komi_empty"))
                }
                else -> LazyColumn(
                    modifier = Modifier.testTag("komi_list"),
                    contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(queue, key = { it.id }) { t -> DeliverTicketCard(t, now, deliver) }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

// ───────── B) Masa görünümü ─────────

/** Masa satırları (garson LazyColumn'u ve müdür panosu paylaşır). */
fun LazyListScope.tableItems(
    summaries: List<TableSummary>, expanded: Set<String>, onToggle: (String) -> Unit, now: State<Long>, onDeliver: (Ticket) -> Unit,
    onBill: ((TableSummary) -> Unit)? = null
) {
    items(summaries, key = { "table_${it.key}" }) { t ->
        val open = t.key in expanded
        val level = if (t.hazir > 0) UrgencyLevel.ATTENTION else UrgencyLevel.NORMAL
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(if (t.hazir > 0) 2.dp else 1.dp, if (t.hazir > 0) BrandGold else urgencyColor(level)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("table_card_${t.key}")
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val summary = "Yeni ${t.yeni} · Hazırlanıyor ${t.hazirlaniyor} · Hazır ${t.hazir}"
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onToggle(t.key) }
                        .semantics { contentDescription = "${t.masaAd}: $summary" + if (open) ", açık" else ", kapalı" },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(t.masaAd, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                        Text(summary, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                    }
                    if (t.hasQr) {
                        Text(
                            "QR", style = MaterialTheme.typography.labelMedium, color = DarkBg,
                            modifier = Modifier.padding(end = 8.dp).background(BrandGold, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    OldestWaitText(t.oldestCreatedMs, now)
                }
                if (t.acikKaldi) {
                    Text("⚠ 24 saatten uzun açık sipariş", style = MaterialTheme.typography.labelMedium, color = StatusAmber,
                        modifier = Modifier.testTag("table_forgotten_${t.key}"))
                }
                if (onBill != null && t.canBill) {
                    OutlinedButton(
                        onClick = { onBill(t) },
                        border = BorderStroke(1.dp, BrandGold),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("table_bill_${t.key}")
                    ) { Text("Hesap (${t.acikSiparis} sipariş)", style = MaterialTheme.typography.labelLarge, color = BrandGold) }
                }
                if (open) t.tickets.forEach { tk -> DeliverTicketCard(tk, now, onDeliver) }
            }
        }
    }
}

/** Masa kartındaki "En eski" süresi: saat yalnızca burada okunur (kart gövdesi tikte yeniden çizilmez). */
@Composable
private fun OldestWaitText(oldestCreatedMs: Long?, now: State<Long>) {
    val text by remember(oldestCreatedMs) {
        derivedStateOf { oldestCreatedMs?.let { "En eski: ${LiveCalls.formatWaitBadge((now.value - it).coerceAtLeast(0L))}" } ?: "—" }
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
}

/** Garson "Masalar" bölümü. Dinleyici yalnızca bu bölüm görünürken (ve ön plandayken) açıktır. */
@Composable
fun TablesView(viewModel: AppViewModel, branchId: String, modifier: Modifier = Modifier) {
    val board by viewModel.branchBoard.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var banner by remember { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(setOf<String>()) }
    val now = rememberMinuteClock()
    val ordersOn = com.example.utils.FeatureFlags.ORDERS_ENABLED
    BranchTicketsEffect(viewModel, branchId, detectReady = false, withOpenOrders = ordersOn)
    LaunchedEffect(banner) { if (banner != null) { delay(6000); banner = null } }
    val deliver = rememberDeliver(viewModel, snackbar) { banner = it }
    val summaries = remember(board.tickets, board.openOrders) { TableSummaries.build(board.tickets, System.currentTimeMillis(), board.openOrders) }
    var billFor by remember { mutableStateOf<TableSummary?>(null) }
    val scope = rememberCoroutineScope()

    billFor?.let { t ->
        BillScreen(viewModel, branchId, t.tableId, t.masaAd, onBack = { billFor = null }, onClosed = { msg -> billFor = null; banner = null; scope.launch { snackbar.showSnackbar(msg) } }, modifier = modifier)
        return
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            banner?.let { ErrorStrip(it, "tables_banner") }
            if (board.truncated) InfoStrip("Liste kısaldı: en eski fişler görünmeyebilir.", "tables_truncated")
            when {
                !board.loaded -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
                summaries.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.TopCenter) {
                    Text("Açık masa yok", style = MaterialTheme.typography.bodyLarge, color = TextSecondary, modifier = Modifier.testTag("tables_empty"))
                }
                else -> LazyColumn(
                    modifier = Modifier.testTag("tables_list"),
                    contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tableItems(summaries, expanded, { k -> expanded = if (k in expanded) expanded - k else expanded + k }, now, deliver,
                        onBill = if (ordersOn) ({ billFor = it }) else null)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

// ───────── C) Müdür panosu ─────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManagerBoardScreen(viewModel: AppViewModel, branchId: String, onBack: () -> Unit, onOpenStations: () -> Unit, modifier: Modifier = Modifier) {
    val board by viewModel.branchBoard.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var banner by remember { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(setOf<String>()) }
    val now = rememberMinuteClock()
    BackHandler { onBack() }
    BranchTicketsEffect(viewModel, branchId, detectReady = false, withPendingQr = true, withOpenOrders = true)
    LaunchedEffect(banner) { if (banner != null) { delay(6000); banner = null } }
    val deliver = rememberDeliver(viewModel, snackbar) { banner = it }

    val counts by remember(board.tickets) { derivedStateOf { ManagerBoard.counts(board.tickets, now.value) } }
    val overdue by remember(board.tickets) { derivedStateOf { ManagerBoard.overdue(board.tickets, now.value) } }
    val summaries = remember(board.tickets, board.openOrders) { TableSummaries.build(board.tickets, System.currentTimeMillis(), board.openOrders) }
    val forgotten = remember(board.openOrders) { TableSummaries.forgotten(board.openOrders) }
    var billFor by remember { mutableStateOf<TableSummary?>(null) }
    val scope = rememberCoroutineScope()

    billFor?.let { t ->
        BillScreen(viewModel, branchId, t.tableId, t.masaAd, onBack = { billFor = null }, onClosed = { msg -> billFor = null; scope.launch { snackbar.showSnackbar(msg) } }, modifier = modifier)
        return
    }

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("Pano", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(), color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("board_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenStations, modifier = Modifier.testTag("board_open_stations")) {
                        Icon(Icons.Default.Kitchen, contentDescription = "İstasyonlar", tint = TextSecondary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = DarkBg
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).okunurGenislik()) {
            banner?.let { ErrorStrip(it, "board_banner") }
            if (board.truncated) InfoStrip("Liste kısaldı: en eski fişler görünmeyebilir.", "board_truncated")
            if (!board.loaded) {
                Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
            } else LazyColumn(
                modifier = Modifier.testTag("board_list"),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { Text("İstasyonlar", style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.semantics { contentDescription = "İstasyonlar" }) }
                items(counts, key = { "count_${it.istasyon}" }) { c ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        border = BorderStroke(if (c.gecikti > 0) 3.dp else 1.dp, if (c.gecikti > 0) StatusRed else BorderColor),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("board_count_${c.istasyon}")
                    ) {
                        val text = "${TicketStatus.istasyonLabel(c.istasyon)}: Yeni ${c.yeni} · Hazırlanıyor ${c.hazirlaniyor} · Hazır ${c.hazir}" +
                            if (c.gecikti > 0) " · Gecikti ${c.gecikti}" else ""
                        Text(text, style = MaterialTheme.typography.bodyLarge, color = TextPrimary, modifier = Modifier.padding(16.dp).semantics { contentDescription = text })
                    }
                }
                item { Text("Dikkat / gecikmiş fişler (${overdue.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary) }
                if (overdue.isEmpty()) {
                    item { Text("Gecikmiş fiş yok", style = MaterialTheme.typography.bodyLarge, color = TextSecondary, modifier = Modifier.testTag("board_overdue_empty")) }
                } else {
                    items(overdue, key = { "overdue_${it.id}" }) { t ->
                        StationTicketCard(t, t.istasyon, now, readOnly = true, onAction = { _, _ -> }, showUrgency = true)
                    }
                }
                item { Text("Onay bekleyen QR siparişleri (${board.pendingQr.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary) }
                if (board.pendingQr.isEmpty()) {
                    item { Text(if (board.pendingQrLoaded) "Onay bekleyen sipariş yok" else "Yükleniyor…", style = MaterialTheme.typography.bodyLarge, color = TextSecondary, modifier = Modifier.testTag("board_qr_empty")) }
                } else {
                    items(board.pendingQr, key = { "qr_${it.id}" }) { o -> PendingQrCard(o, now) }
                }
                if (forgotten.isNotEmpty()) {
                    item {
                        val text = "Unutulmuş masalar (24 sa+): " + forgotten.joinToString { (ad, n) -> if (n > 1) "$ad ($n)" else ad }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = DarkSurface),
                            border = BorderStroke(2.dp, StatusAmber), shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("board_forgotten")
                        ) { Text(text, style = MaterialTheme.typography.bodyLarge, color = StatusAmber, modifier = Modifier.padding(16.dp).semantics { contentDescription = text }) }
                    }
                }
                item { Text("Masalar (${summaries.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary) }
                if (summaries.isEmpty()) {
                    item { Text("Açık masa yok", style = MaterialTheme.typography.bodyLarge, color = TextSecondary) }
                } else {
                    tableItems(summaries, expanded, { k -> expanded = if (k in expanded) expanded - k else expanded + k }, now, deliver,
                        onBill = { billFor = it })
                }
            }
        }
    }
}

@Composable
private fun PendingQrCard(o: PendingQrOrder, now: State<Long>) {
    val wait = o.waitMs(now.value)
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, if (o.uyariliSayisi > 0) StatusAmber else BorderColor),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("board_qr_${o.id}")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(o.masaAd.ifBlank { "—" }, style = MaterialTheme.typography.headlineSmall, color = TextPrimary, modifier = Modifier.weight(1f))
                Text(wait?.let { "Bekliyor: ${LiveCalls.formatWaitBadge(it)}" } ?: "—", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
            Text(
                "${o.kalemSayisi} kalem" + if (o.uyariliSayisi > 0) " · ⚠ ${o.uyariliSayisi} uyarılı (tükendi/pasif)" else "",
                style = MaterialTheme.typography.bodyLarge, color = if (o.uyariliSayisi > 0) StatusAmber else TextPrimary
            )
            if (o.musteriNotu.isNotBlank()) Text("Müşteri notu: ${o.musteriNotu}", style = MaterialTheme.typography.bodyLarge, color = BrandGoldLight)
            Text("Garson çağrıyı onaylayınca fişe dönüşür.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}
