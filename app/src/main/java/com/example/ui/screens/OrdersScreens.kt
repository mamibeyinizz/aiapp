package com.example.ui

import com.example.ui.screenHeading
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.semantics.Role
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
import com.example.utils.MenuSearch
import com.example.utils.TableLabels
import com.example.utils.QrTicket
import com.example.utils.MenuOptions
import com.example.utils.TicketLineText
import com.example.data.MenuOption
import com.example.utils.TicketStatus
import com.example.viewmodel.AppViewModel
import com.example.ui.components.okunurGenislik

// --- F2: Garson "Siparişler" sekmesi (FeatureFlags.ORDERS_ENABLED) ---

@Composable
fun WaiterOrdersTab(viewModel: AppViewModel) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    val pushTarget by viewModel.pushTarget.collectAsStateWithLifecycle()
    LaunchedEffect(pushTarget) {
        if (pushTarget == com.example.utils.TicketPush.TARGET_MY_TICKETS) { section = 0; viewModel.consumePushTarget() }
    }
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
            title = { Text("Fiş iptal edilsin mi?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
            text = { Text("${target.masaAd} · ${TicketStatus.istasyonLabel(target.istasyon)}", style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = {
                    cancelTarget = null
                    viewModel.cancelTicket(target.id) { err -> message = err }
                }, modifier = Modifier.testTag("ticket_cancel_confirm")) { Text("İptal et", color = StatusRedText) }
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
            ticket.createdAt?.toDate()?.let {
                Text(
                    "Gönderildi · " + com.example.utils.RelativeTime.format(it.time, System.currentTimeMillis()),
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary,
                    modifier = Modifier.testTag("ticket_time_${ticket.id}")
                )
            }
            if (QrTicket.isQr(ticket.kaynak)) {
                Text("QR menüden · onayladığınız sipariş", style = MaterialTheme.typography.labelMedium, color = BrandGold,
                    modifier = Modifier.testTag("ticket_qr_${ticket.id}"))
            }
            ticket.kalemler.forEach { k ->
                val warn = QrTicket.warningLabel(k.uyari)
                Text(
                    (if (warn != null) "⚠ $warn: " else "") + TicketLineText.title(k) + if (k.not.isNotBlank()) " — ${k.not}" else "",
                    style = MaterialTheme.typography.bodyMedium, color = if (warn != null) StatusRedText else TextSecondary,
                    modifier = if (warn != null) Modifier.testTag("ticket_uyari_${ticket.id}_${k.itemId}")
                        .semantics { contentDescription = QrTicket.warningDescription(k.ad, k.uyari) ?: "" } else Modifier
                )
                TicketLineText.extras(k.ekstraAdlar)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = BrandGoldLight) }
            }
            if (ticket.musteriNotu.isNotBlank()) {
                Text("Müşteri notu: ${ticket.musteriNotu}", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            }
            if (TicketStatus.waiterCanCancel(ticket.durum)) {
                OutlinedButton(
                    onClick = onCancel,
                    border = BorderStroke(1.dp, StatusRed),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("ticket_cancel_${ticket.id}")
                ) { Text("İptal et", color = StatusRedText, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

private fun statusColors(durum: String): Pair<Color, Color> = when (durum) {
    TicketStatus.YENI -> BrandGold to DarkBg
    TicketStatus.HAZIRLANIYOR -> StatusAmber to DarkBg
    TicketStatus.HAZIR -> StatusGreenText to DarkBg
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
    // Satır anahtarları (porsiyon/ekstra kombinasyonu başına). Sunucu itemId döndürür → o ürünün tüm satırları.
    val unavailable = remember(cart, serverFlagged, menu.items) {
        val fromMenu = if (menu.items.isEmpty()) emptySet() else cart.unavailableIn(menu.items)
        cart.keysOfItems(serverFlagged) + fromMenu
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
                onCart = { cart = it; if (it.isEmpty) showSummary = false },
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
    val sorted = remember(tables) { TableLabels.sorted(TableLabels.active(tables)) }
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
                ) { Text(TableLabels.label(t), style = MaterialTheme.typography.labelLarge) }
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
    var optionsFor by remember { mutableStateOf<MenuItem?>(null) }

    optionsFor?.let { item ->
        OptionSheet(item, onDismiss = { optionsFor = null }) { porsiyon, ekstralar ->
            onCart(cart.addConfigured(item, porsiyon, ekstralar)); optionsFor = null
        }
    }

    noteFor?.let { item ->
        NoteDialog(item.ad, cart.noteOf(item.id), onDismiss = { noteFor = null }) { text ->
            onCart(cart.setNote(item.id, text)); noteFor = null
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(TableLabels.label(table), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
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
                                flagged = cart.lines.any { it.itemId == item.id && it.key in unavailable },
                                onAdd = {
                                    if (item.hasOptions) optionsFor = item
                                    else onCart(cart.add(item.id, item.ad, item.fiyatKurus))
                                },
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
                Text(item.ad, style = MaterialTheme.typography.titleMedium, color = if (item.tukendiEtkin) TextSecondary else TextPrimary)
                Text(
                    if (item.tukendiEtkin) "Tükendi"
                    else MenuOptions.priceLabel(item) + if (item.hasOptions) " · seçenekli" else "",
                    style = MaterialTheme.typography.bodyMedium, color = if (item.tukendiEtkin) StatusRedText else TextSecondary
                )
                if (note.isNotBlank()) Text("Not: $note", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            if (qty > 0 && item.hasOptions) {
                // Kombinasyonlar ayrı satır: azaltma/not sepetten yapılır.
                Text("$qty", style = MaterialTheme.typography.titleLarge, color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp).semantics { stateDescription = "Sepette $qty adet" })
            } else if (qty > 0) {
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
                enabled = !item.tukendiEtkin && qty < OrderCart.MAX_QTY,
                modifier = Modifier.size(48.dp).testTag("order_plus_${item.id}")
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = if (item.hasOptions) "${item.ad}: seçenek seç ve ekle" else "${item.ad} ekle",
                    tint = if (item.tukendiEtkin) TextSecondary else BrandGold
                )
            }
        }
    }
}

@Composable
private fun RemoveUnavailableButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, StatusRed),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("order_remove_unavailable")
    ) { Text("Tükenenleri çıkar ($count)", color = StatusRedText, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun NoteDialog(itemName: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$itemName — not", style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(OrderCart.MAX_NOTE) },
                supportingText = { Text("${text.length}/${OrderCart.MAX_NOTE}", style = MaterialTheme.typography.bodySmall) },
                modifier = Modifier.fillMaxWidth().testTag("order_note_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(text) },
                colors = dialogPrimaryButtonColors(),
                modifier = Modifier.heightIn(min = 48.dp).testTag("order_note_save")
            ) { Text("Kaydet", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
        containerColor = DarkSurface
    )
}

@Composable
private fun OrderSummary(
    table: Table, cart: OrderCart, sending: Boolean, error: String?, unavailable: Set<String>,
    onRemoveUnavailable: () -> Unit, onCart: (OrderCart) -> Unit, onBack: () -> Unit, onClear: () -> Unit, onSend: () -> Unit
) {
    var noteFor by remember { mutableStateOf<com.example.utils.CartLine?>(null) }
    noteFor?.let { l ->
        NoteDialog(l.ad, cart.noteOf(l.key), onDismiss = { noteFor = null }) { text -> onCart(cart.setNote(l.key, text)); noteFor = null }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, enabled = !sending, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Menüye dön", tint = TextPrimary)
            }
            Text("Sepet · ${TableLabels.label(table)}", style = MaterialTheme.typography.titleMedium, color = TextPrimary,
                modifier = Modifier.semantics { heading() })
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cart.lines, key = { it.key }) { l ->
                val bad = l.key in unavailable
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("summary_line_${l.key}")
                    .semantics { if (bad) stateDescription = "Sipariş verilemez" }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(TicketLineText.title(l.adet.toLong(), l.ad, l.porsiyonAd) + if (bad) " — sipariş verilemez" else "",
                            style = MaterialTheme.typography.bodyMedium, color = if (bad) StatusRedText else TextPrimary)
                        TicketLineText.extras(l.ekstralar.map { it.ad })?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = BrandGoldLight)
                        }
                        if (l.not.isNotBlank()) Text("Not: ${l.not}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text(Money.format(l.fiyatKurus * l.adet), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    IconButton(onClick = { noteFor = l }, enabled = !sending, modifier = Modifier.size(48.dp).testTag("summary_note_${l.key}")) {
                        Icon(Icons.Default.Edit, contentDescription = "${l.ad} için not", tint = TextSecondary)
                    }
                    IconButton(onClick = { onCart(cart.remove(l.key)) }, enabled = !sending, modifier = Modifier.size(48.dp).testTag("summary_minus_${l.key}")) {
                        Icon(Icons.Default.Remove, contentDescription = "${l.ad} azalt", tint = TextPrimary)
                    }
                    IconButton(
                        onClick = { onCart(cart.increment(l.key)) }, enabled = !sending && !bad && l.adet < OrderCart.MAX_QTY,
                        modifier = Modifier.size(48.dp).testTag("summary_plus_${l.key}")
                    ) { Icon(Icons.Default.Add, contentDescription = "${l.ad} artır", tint = BrandGold) }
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
        ) { Text("Sepeti temizle", color = StatusRedText, style = MaterialTheme.typography.labelLarge) }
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
                title = { Text("Menü", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(), color = TextPrimary) },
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
        Column(Modifier.fillMaxSize().padding(padding).okunurGenislik()) {
            error?.let { InlineError(it) }
            val menuError = menu.error?.takeIf { menu.branchId == branchId }
            menuError?.let { InlineError(it) }
            when {
                menu.loading && items.isEmpty() -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
                // Hata varken "menü boş" denmez (yanlış bilgi): yalnızca hata + tekrar dene.
                items.isEmpty() && menuError != null -> TextButton(
                    onClick = { viewModel.loadMenu(branchId, force = true) },
                    modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp).testTag("menu_retry")
                ) { Text("Tekrar dene") }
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

/**
 * F6: istasyon "Menü" paneli (mutfak/bar): yalnız kendi istasyonunun ürünleri, arama, tükendi anahtarı.
 * Sunucu da denetler (setItemSoldOut: mutfak/bar yalnız kendi istasyonu). WP'de tükendi → anahtar pasif.
 */
@Composable
fun StationMenuPanel(viewModel: AppViewModel, branchId: String, istasyon: String, modifier: Modifier = Modifier) {
    val menu by viewModel.menuState.collectAsStateWithLifecycle()
    var busyItem by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(branchId) { viewModel.loadMenu(branchId) }
    val all = if (menu.branchId == branchId) menu.items else emptyList()
    val items = remember(all, istasyon, query) { MenuSearch.filter(all, istasyon, query) }

    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(40) },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            placeholder = { Text("Ürün ara", style = MaterialTheme.typography.bodyLarge) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("station_menu_search")
        )
        error?.let { InlineError(it) }
        val panelError = menu.error?.takeIf { menu.branchId == branchId }
        panelError?.let { InlineError(it) }
        when {
            menu.loading && all.isEmpty() -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
            items.isEmpty() && all.isEmpty() && panelError != null -> TextButton(
                onClick = { viewModel.loadMenu(branchId, force = true) },
                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp).testTag("station_menu_retry")
            ) { Text("Tekrar dene") }
            items.isEmpty() -> EmptyState(if (all.isEmpty()) MENU_EMPTY_MESSAGE else "Eşleşen ürün yok.")
            else -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("station_menu_list")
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
        // WP'nin kendi tükendisi uygulamadan değiştirilemez: anahtar pasif, etiket açıklar.
        Text(if (item.wpTukendi) "WP'de tükendi" else "Tükendi", style = MaterialTheme.typography.labelMedium,
            color = if (item.tukendiEtkin) StatusRedText else TextSecondary,
            modifier = Modifier.padding(end = 8.dp).testTag("menu_soldout_label_${item.id}"))
        Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), Alignment.Center) {
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = BrandGold, strokeWidth = 2.dp)
            else Switch(
                checked = item.tukendiEtkin,
                onCheckedChange = onToggle,
                enabled = !item.wpTukendi,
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
        text, style = MaterialTheme.typography.bodyMedium, color = StatusRedText,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("inline_error")
    )
}

/**
 * F5c: porsiyon/ekstra seçimi. Porsiyonlu üründe porsiyon ZORUNLU (sunucuyla aynı): tek porsiyon varsa seçili gelir,
 * yoksa hiçbiri seçili değildir ve "Sepete ekle" pasiftir. Ekstra sınırı dolunca kalanlar pasif.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionSheet(item: MenuItem, onDismiss: () -> Unit, onAdd: (MenuOption?, List<MenuOption>) -> Unit) {
    var porsiyon by remember(item.id) { mutableStateOf(item.porsiyonlar.singleOrNull()) }
    var ekstralar by remember(item.id) { mutableStateOf(listOf<MenuOption>()) }
    val maks = MenuOptions.maxExtras(item)
    val needsPortion = item.porsiyonlar.isNotEmpty()
    val canAdd = !needsPortion || porsiyon != null
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = DarkSurface, modifier = Modifier.testTag("option_sheet")) {
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(item.ad, style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.semantics { heading() })
            }
            if (needsPortion) {
                item { Text("Porsiyon (zorunlu)", style = MaterialTheme.typography.bodyMedium, color = TextSecondary, modifier = Modifier.padding(top = 12.dp)) }
                items(item.porsiyonlar, key = { "p_${it.id}" }) { p ->
                    val sel = porsiyon?.id == p.id
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = sel, role = Role.RadioButton, onClick = { porsiyon = p })
                            .testTag("option_portion_${p.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = sel, onClick = null)
                        Text(p.ad, style = MaterialTheme.typography.bodyLarge, color = TextPrimary, modifier = Modifier.weight(1f).padding(start = 8.dp))
                        Text(Money.format(p.fiyatKurus), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }
            }
            if (item.ekstralar.isNotEmpty()) {
                item {
                    Text("Ekstralar (en fazla $maks)", style = MaterialTheme.typography.bodyMedium, color = TextSecondary, modifier = Modifier.padding(top = 12.dp))
                }
                items(item.ekstralar, key = { "e_${it.id}" }) { e ->
                    val on = ekstralar.any { it.id == e.id }
                    val enabled = on || ekstralar.size < maks
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(value = on, enabled = enabled, role = Role.Checkbox,
                                onValueChange = { v -> ekstralar = if (v) ekstralar + e else ekstralar.filterNot { it.id == e.id } })
                            .testTag("option_extra_${e.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = on, onCheckedChange = null, enabled = enabled)
                        Text(e.ad, style = MaterialTheme.typography.bodyLarge, color = if (enabled) TextPrimary else TextSecondary,
                            modifier = Modifier.weight(1f).padding(start = 8.dp))
                        Text("+ " + Money.format(e.fiyatKurus), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }
            }
            item {
                Button(
                    onClick = { onAdd(porsiyon, ekstralar) },
                    enabled = canAdd,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = DarkBg),
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 56.dp).testTag("option_add")
                ) {
                    Text(
                        if (canAdd) "Sepete ekle · ${Money.format(MenuOptions.unitPrice(item, porsiyon, ekstralar))}" else "Porsiyon seçin",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
