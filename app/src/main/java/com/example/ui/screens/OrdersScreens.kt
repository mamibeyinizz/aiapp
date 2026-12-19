package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MenuItem
import com.example.data.Table
import com.example.data.Ticket
import com.example.ui.theme.*
import com.example.utils.Money
import com.example.utils.OrderCart
import com.example.utils.QrTicket
import com.example.utils.TicketStatus
import com.example.viewmodel.AppViewModel

// --- F2: Garson "Siparişler" sekmesi (FeatureFlags.ORDERS_ENABLED) ---

@Composable
fun WaiterOrdersTab(viewModel: AppViewModel) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    // Dinleyici WaiterMainScreen'de (ön plandayken, sekmeden bağımsız): hazır fişler her sekmede duyulur.
    Column(Modifier.fillMaxSize()) {
        FilterButtonRow(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            FilterTabButton("Siparişlerim", section == 0, { section = 0 }, "orders_section_mine")
            FilterTabButton("Yeni Sipariş", section == 1, { section = 1 }, "orders_section_new")
            FilterTabButton("Masalar", section == 2, { section = 2 }, "orders_section_tables")
        }
        when (section) {
            0 -> MyTicketsList(viewModel)
            2 -> TablesView(viewModel, viewModel.userBranchId.collectAsStateWithLifecycle().value, Modifier.weight(1f))
            else -> NewOrderFlow(viewModel, onSent = { section = 0 })
        }
    }
}

@Composable
private fun MyTicketsList(viewModel: AppViewModel) {
    val tickets by viewModel.myTickets.collectAsStateWithLifecycle()
    var cancelTarget by remember { mutableStateOf<Ticket?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val target = cancelTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text("Fiş iptal edilsin mi?", style = MaterialTheme.typography.titleMedium) },
            text = { Text("${target.masaAd} · ${TicketStatus.istasyonLabel(target.istasyon)}", style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = {
                    cancelTarget = null
                    viewModel.cancelTicket(target.id) { err -> message = err }
                }, modifier = Modifier.testTag("ticket_cancel_confirm")) { Text("İptal et", color = StatusRed) }
            },
            dismissButton = { TextButton(onClick = { cancelTarget = null }) { Text("Vazgeç") } },
            containerColor = DarkSurface
        )
    }
    Column(Modifier.fillMaxSize()) {
        message?.let { InlineError(it) }
        if (tickets.isEmpty()) {
            EmptyState("Henüz sipariş göndermediniz.")
            return
        }
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.testTag("my_tickets_list")
        ) {
            items(tickets, key = { it.id }) { t -> TicketCard(t, onCancel = { cancelTarget = t }) }
        }
    }
}

@Composable
fun TicketCard(ticket: Ticket, onCancel: () -> Unit) {
    val (bg, fg) = statusColors(ticket.durum)
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, BorderColor),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("ticket_${ticket.id}")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${ticket.masaAd} · ${TicketStatus.istasyonLabel(ticket.istasyon)}",
                    style = MaterialTheme.typography.titleMedium, color = TextPrimary,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    TicketStatus.label(ticket.durum),
                    style = MaterialTheme.typography.labelMedium, color = fg,
                    modifier = Modifier.background(bg, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
                        .semantics { contentDescription = "Durum: ${TicketStatus.label(ticket.durum)}" }
                )
            }
            if (QrTicket.isQr(ticket.kaynak)) {
                Text("QR menüden · onayladığınız sipariş", style = MaterialTheme.typography.labelMedium, color = BrandGold,
                    modifier = Modifier.testTag("ticket_qr_${ticket.id}"))
            }
            ticket.kalemler.forEach { k ->
                val warn = QrTicket.warningLabel(k.uyari)
                Text(
                    (if (warn != null) "⚠ $warn: " else "") + "${k.adet} × ${k.ad}" + if (k.not.isNotBlank()) " — ${k.not}" else "",
                    style = MaterialTheme.typography.bodyMedium, color = if (warn != null) StatusRed else TextSecondary,
                    modifier = if (warn != null) Modifier.testTag("ticket_uyari_${ticket.id}_${k.itemId}")
                        .semantics { contentDescription = QrTicket.warningDescription(k.ad, k.uyari) ?: "" } else Modifier
                )
            }
            if (ticket.musteriNotu.isNotBlank()) {
                Text("Müşteri notu: ${ticket.musteriNotu}", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            }
            if (TicketStatus.waiterCanCancel(ticket.durum)) {
                OutlinedButton(
                    onClick = onCancel,
                    border = BorderStroke(1.dp, StatusRed),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("ticket_cancel_${ticket.id}")
                ) { Text("İptal et", color = StatusRed, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

private fun statusColors(durum: String): Pair<Color, Color> = when (durum) {
    TicketStatus.YENI -> BrandGold to DarkBg
    TicketStatus.HAZIRLANIYOR -> StatusAmber to DarkBg
    TicketStatus.HAZIR -> StatusGreen to BrandOffWhite
    TicketStatus.IPTAL -> StatusRed to BrandOffWhite
    else -> DarkSurfaceSecondary to TextPrimary
}

/** Yeni Sipariş: masa → menü (+/−, not) → özet → Gönder. */
@Composable
private fun NewOrderFlow(viewModel: AppViewModel, onSent: () -> Unit) {
    val branchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val tables by viewModel.tables.collectAsStateWithLifecycle()
    val menu by viewModel.menuState.collectAsStateWithLifecycle()
    var table by remember { mutableStateOf<Table?>(null) }
    var cart by remember { mutableStateOf(OrderCart()) }
    var showSummary by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Sunucunun "sipariş verilemez" dediği kalemler (menü yenilenene/çıkarılana kadar işaretli kalır).
    var serverFlagged by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Menü yüklüyse: menüde olmayan/tükenen kalemler de işaretlenir (boş/hatalı menüde işaretleme yok).
    val unavailable = remember(cart, serverFlagged, menu.items) {
        val fromMenu = if (menu.items.isEmpty()) emptySet() else cart.unavailableIn(menu.items)
        (serverFlagged + fromMenu).intersect(cart.lines.map { it.itemId }.toSet())
    }
    val removeUnavailable = {
        cart = cart.without(unavailable); serverFlagged = emptySet(); error = null
    }

    LaunchedEffect(branchId) {
        viewModel.loadTablesOnce(branchId)
        viewModel.loadMenu(branchId)
    }

    val selected = table
    when {
        selected == null -> TablePicker(tables) { table = it }
        showSummary -> {
            BackHandler(enabled = !sending) { showSummary = false }
            OrderSummary(
                table = selected, cart = cart, sending = sending, error = error, unavailable = unavailable,
                onRemoveUnavailable = { removeUnavailable(); if (cart.isEmpty) showSummary = false },
                onBack = { showSummary = false },
                onClear = {
                    cart = OrderCart(); showSummary = false; error = null; serverFlagged = emptySet()
                    viewModel.clearPendingOrder()
                },
                onSend = {
                    sending = true; error = null
                    viewModel.submitOrder(selected.id, cart) { err, bad ->
                        sending = false
                        if (err == null) {
                            cart = OrderCart(); showSummary = false; table = null; serverFlagged = emptySet()
                            onSent()
                        } else {
                            error = err
                            serverFlagged = bad.toSet() // menü ViewModel'de otomatik yeniden okundu
                        }
                    }
                }
            )
        }
        else -> {
            BackHandler { table = null }
            MenuPicker(
                table = selected, menu = menu, cart = cart, unavailable = unavailable,
                onRemoveUnavailable = removeUnavailable,
                onCart = { cart = it },
                onChangeTable = { table = null },
                onRetry = { viewModel.loadMenu(branchId, force = true) },
                onNext = { showSummary = true }
            )
        }
    }
}

@Composable
private fun TablePicker(tables: List<Table>, onPick: (Table) -> Unit) {
    val sorted = remember(tables) { tables.sortedWith(compareBy({ it.masaNo.toIntOrNull() ?: Int.MAX_VALUE }, { it.masaNo })) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Masa seçin", style = MaterialTheme.typography.titleMedium, color = TextPrimary,
            modifier = Modifier.padding(vertical = 8.dp).semantics { heading() })
        if (sorted.isEmpty()) {
            EmptyState("Bu şubede tanımlı masa yok.")
            return
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("order_table_list")) {
            items(sorted, key = { it.id }) { t ->
                Button(
                    onClick = { onPick(t) },
                    colors = ButtonDefaults.buttonColors(containerColor = DarkSurface, contentColor = TextPrimary),
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("order_table_${t.id}")
                ) { Text("Masa ${t.masaNo}", style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MenuPicker(
    table: Table,
    menu: AppViewModel.MenuUiState,
    cart: OrderCart,
    unavailable: Set<String>,
    onRemoveUnavailable: () -> Unit,
    onCart: (OrderCart) -> Unit,
    onChangeTable: () -> Unit,
    onRetry: () -> Unit,
    onNext: () -> Unit
) {
    val categories = remember(menu.items) { menu.items.map { it.kategori }.distinct() }
    var category by rememberSaveable { mutableStateOf("") }
    val current = category.takeIf { it in categories } ?: categories.firstOrNull().orEmpty()
    var noteFor by remember { mutableStateOf<MenuItem?>(null) }

    noteFor?.let { item ->
        NoteDialog(item.ad, cart.noteOf(item.id), onDismiss = { noteFor = null }) { text ->
            onCart(cart.setNote(item.id, text)); noteFor = null
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Masa ${table.masaNo}", style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
            TextButton(onClick = onChangeTable, modifier = Modifier.heightIn(min = 48.dp).testTag("order_change_table")) {
                Text("Masayı değiştir", style = MaterialTheme.typography.labelLarge)
            }
        }
        // Aşağı çekip yenile: menü tek seferlik yeniden okunur (dinleyici yok).
        PullToRefreshBox(
            isRefreshing = menu.loading && menu.items.isNotEmpty(),
            onRefresh = onRetry,
            modifier = Modifier.weight(1f).testTag("order_menu_refresh")
        ) {
            when {
                menu.loading && menu.items.isEmpty() -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
                menu.error != null && menu.items.isEmpty() -> {
                    InlineError(menu.error)
                    TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp)) { Text("Tekrar dene") }
                }
                menu.items.isEmpty() -> EmptyState(MENU_EMPTY_MESSAGE)
                else -> {
                    FilterButtonRow(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        categories.forEach { c -> FilterTabButton(c, c == current, { category = c }, "order_cat_$c") }
                    }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(menu.items.filter { it.kategori == current }, key = { it.id }) { item ->
                            MenuOrderRow(
                                item = item, qty = cart.qtyOf(item.id), note = cart.noteOf(item.id),
                            flagged = item.id in unavailable,
                                onAdd = { onCart(cart.add(item.id, item.ad, item.fiyatKurus)) },
                                onRemove = { onCart(cart.remove(item.id)) },
                                onNote = { noteFor = item }
                            )
                        }
                    }
                }
            }
        }
        if (unavailable.isNotEmpty()) RemoveUnavailableButton(unavailable.size, onRemoveUnavailable)
        if (!cart.isEmpty) {
            Button(
                onClick = onNext,
                colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = DarkBg),
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 56.dp).testTag("order_to_summary")
            ) { Text("Sepet: ${cart.totalQty} ürün · ${Money.format(cart.totalKurus)}", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun MenuOrderRow(item: MenuItem, qty: Int, note: String, flagged: Boolean, onAdd: () -> Unit, onRemove: () -> Unit, onNote: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(if (flagged) 2.dp else 1.dp, if (flagged) StatusRed else if (qty > 0) BrandGold else BorderColor),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("order_item_${item.id}")
            .semantics { if (flagged) stateDescription = "Sipariş verilemez" }
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.ad, style = MaterialTheme.typography.titleMedium, color = if (item.tukendi) TextSecondary else TextPrimary)
                Text(
                    if (item.tukendi) "Tükendi" else Money.format(item.fiyatKurus),
                    style = MaterialTheme.typography.bodyMedium, color = if (item.tukendi) StatusRed else TextSecondary
                )
                if (note.isNotBlank()) Text("Not: $note", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            if (qty > 0) {
                IconButton(onClick = onNote, modifier = Modifier.size(48.dp).testTag("order_note_${item.id}")) {
                    Icon(Icons.Default.Edit, contentDescription = "${item.ad} için not", tint = TextSecondary)
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(48.dp).testTag("order_minus_${item.id}")) {
                    Icon(Icons.Default.Remove, contentDescription = "${item.ad} azalt", tint = TextPrimary)
                }
                Text("$qty", style = MaterialTheme.typography.titleLarge, color = TextPrimary,
                    modifier = Modifier.semantics { stateDescription = "$qty adet" })
            }
            IconButton(
                onClick = onAdd,
                enabled = !item.tukendi && qty < OrderCart.MAX_QTY,
                modifier = Modifier.size(48.dp).testTag("order_plus_${item.id}")
            ) { Icon(Icons.Default.Add, contentDescription = "${item.ad} ekle", tint = if (item.tukendi) TextSecondary else BrandGold) }
        }
    }
}

@Composable
private fun RemoveUnavailableButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, StatusRed),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("order_remove_unavailable")
    ) { Text("Tükenenleri çıkar ($count)", color = StatusRed, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun NoteDialog(itemName: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$itemName — not", style = MaterialTheme.typography.titleMedium) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(OrderCart.MAX_NOTE) },
                supportingText = { Text("${text.length}/${OrderCart.MAX_NOTE}", style = MaterialTheme.typography.bodySmall) },
                modifier = Modifier.fillMaxWidth().testTag("order_note_input")
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, modifier = Modifier.testTag("order_note_save")) { Text("Kaydet") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
        containerColor = DarkSurface
    )
}

@Composable
private fun OrderSummary(
    table: Table, cart: OrderCart, sending: Boolean, error: String?, unavailable: Set<String>,
    onRemoveUnavailable: () -> Unit, onBack: () -> Unit, onClear: () -> Unit, onSend: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, enabled = !sending, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Menüye dön", tint = TextPrimary)
            }
            Text("Sepet · Masa ${table.masaNo}", style = MaterialTheme.typography.titleMedium, color = TextPrimary,
                modifier = Modifier.semantics { heading() })
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cart.lines, key = { it.itemId }) { l ->
                val bad = l.itemId in unavailable
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("summary_line_${l.itemId}")
                    .semantics { if (bad) stateDescription = "Sipariş verilemez" }) {
                    Column(Modifier.weight(1f)) {
                        Text("${l.adet} × ${l.ad}" + if (bad) " — sipariş verilemez" else "", style = MaterialTheme.typography.bodyMedium,
                            color = if (bad) StatusRed else TextPrimary)
                        if (l.not.isNotBlank()) Text("Not: ${l.not}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Text(Money.format(l.fiyatKurus * l.adet), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
        }
        HorizontalDivider(color = BorderColor)
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text("Toplam", style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
            Text(Money.format(cart.totalKurus), style = MaterialTheme.typography.titleLarge, color = BrandGold,
                modifier = Modifier.testTag("order_total"))
        }
        error?.let { InlineError(it) }
        if (unavailable.isNotEmpty()) RemoveUnavailableButton(unavailable.size, onRemoveUnavailable, Modifier.padding(bottom = 8.dp))
        Button(
            onClick = onSend,
            enabled = !sending && unavailable.isEmpty(), // işaretli kalem varken Gönder pasif
            colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = DarkBg),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("order_send")
        ) {
            if (sending) CircularProgressIndicator(Modifier.size(20.dp), color = DarkBg, strokeWidth = 2.dp)
            else Text(if (error == null) "Gönder" else "Tekrar gönder", style = MaterialTheme.typography.labelLarge)
        }
        TextButton(
            onClick = onClear,
            enabled = !sending,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(bottom = 8.dp).testTag("order_clear")
        ) { Text("Sepeti temizle", color = StatusRed, style = MaterialTheme.typography.labelLarge) }
    }
}

// --- F2: Menü ekranı (yalnızca okuma + tükendi anahtarı; müdür/admin) ---

const val MENU_EMPTY_MESSAGE = "Menü henüz WP'den aktarılmadı"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuScreen(viewModel: AppViewModel, branchId: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val menu by viewModel.menuState.collectAsStateWithLifecycle()
    var busyItem by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    BackHandler { onBack() }
    LaunchedEffect(branchId) { viewModel.loadMenu(branchId) }
    val items = if (menu.branchId == branchId) menu.items else emptyList()

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("Menü", style = MaterialTheme.typography.headlineMedium, color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextPrimary) }
                },
                actions = {
                    IconButton(onClick = { viewModel.loadMenu(branchId, force = true) }, modifier = Modifier.testTag("menu_refresh")) {
                        Icon(Icons.Default.Refresh, contentDescription = "Menüyü yenile", tint = TextSecondary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        },
        containerColor = DarkBg
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            error?.let { InlineError(it) }
            menu.error?.takeIf { menu.branchId == branchId }?.let { InlineError(it) }
            when {
                menu.loading && items.isEmpty() -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
                items.isEmpty() -> EmptyState(MENU_EMPTY_MESSAGE)
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("menu_list")
                ) {
                    items(items, key = { it.id }) { item ->
                        MenuSoldOutRow(item, busy = busyItem == item.id) { value ->
                            busyItem = item.id; error = null
                            viewModel.setItemSoldOut(branchId, item.id, value) { err -> busyItem = null; error = err }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuSoldOutRow(item: MenuItem, busy: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(DarkSurface, RoundedCornerShape(12.dp))
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
            .testTag("menu_item_${item.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.ad, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(
                "${item.kategori} · ${TicketStatus.istasyonLabel(item.istasyon)} · ${Money.format(item.fiyatKurus)}",
                style = MaterialTheme.typography.bodyMedium, color = TextSecondary
            )
        }
        Text("Tükendi", style = MaterialTheme.typography.labelMedium, color = if (item.tukendi) StatusRed else TextSecondary,
            modifier = Modifier.padding(end = 8.dp))
        Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), Alignment.Center) {
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = BrandGold, strokeWidth = 2.dp)
            else Switch(
                checked = item.tukendi,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("menu_soldout_${item.id}")
                    .semantics { contentDescription = "${item.ad} tükendi" },
                colors = SwitchDefaults.colors(checkedTrackColor = StatusRed)
            )
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp).testTag("empty_state"), Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
    }
}

@Composable
private fun InlineError(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = StatusRed,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("inline_error")
    )
}
