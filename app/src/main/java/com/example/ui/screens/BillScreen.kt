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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*
import com.example.utils.BillApi
import com.example.utils.Money
import com.example.viewmodel.AppViewModel
import com.example.ui.components.okunurGenislik

/**
 * F7: hesap ekranı (garson + müdür, masa görünümünden "Hesap"). Hesap SUNUCUDA hesaplanır (tableBill); ekran gösterir.
 * "Ödendi" → closeTable. [closeId] ekran başına sabit: çift dokunuş/yeniden deneme aynı kapanışı döndürür.
 * Uyarı (teslim edilmemiş fiş, onay bekleyen QR) → onay → force. Hesap değiştiyse yeni hesap gösterilir, ödeme alınmaz.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillScreen(
    viewModel: AppViewModel, branchId: String, tableId: String, masaAd: String,
    onBack: () -> Unit, onClosed: (String) -> Unit, modifier: Modifier = Modifier,
) {
    var bill by remember { mutableStateOf<BillApi.Bill?>(null) }
    var loading by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<List<BillApi.Warning>?>(null) }
    var confirmPay by remember { mutableStateOf(false) }
    var yontem by rememberSaveable { mutableStateOf("nakit") }
    val closeId = rememberSaveable { BillApi.newCloseId() }
    BackHandler(enabled = !sending) { onBack() }

    val load = {
        loading = true; error = null
        viewModel.fetchTableBill(branchId, tableId) { r ->
            loading = false
            when (r) {
                is BillApi.BillResult.Ok -> bill = r.bill
                is BillApi.BillResult.Error -> error = r.message
            }
        }
    }
    LaunchedEffect(tableId) { load() }

    val pay: (Boolean) -> Unit = pay@{ force ->
        val b = bill ?: return@pay
        if (sending) return@pay
        sending = true; error = null; notice = null
        viewModel.closeTable(branchId, tableId, closeId, b.hesapOzeti, yontem, b.toplamKurus, force) { r ->
            sending = false
            when (r) {
                is BillApi.CloseResult.Closed -> onClosed("${masaAd} kapandı · ${Money.format(r.toplamKurus)}")
                is BillApi.CloseResult.Changed -> { bill = r.bill; notice = "Hesap değişti (yeni sipariş veya iptal). Kontrol edip tekrar onaylayın." }
                is BillApi.CloseResult.NeedsConfirm -> { bill = r.bill; confirm = r.warnings }
                is BillApi.CloseResult.Error -> error = r.message
                is BillApi.CloseResult.Uncertain -> error = r.message
            }
        }
    }

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("Hesap · $masaAd", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(), color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = { if (!sending) onBack() }, modifier = Modifier.testTag("bill_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = { if (!sending) load() }, modifier = Modifier.testTag("bill_refresh")) {
                        Icon(Icons.Default.Refresh, contentDescription = "Hesabı yenile", tint = TextSecondary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        },
        containerColor = DarkBg
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).okunurGenislik()) {
            error?.let { BillStrip(it, StatusRed, "bill_error") }
            notice?.let { BillStrip(it, StatusAmber, "bill_notice") }
            val b = bill
            when {
                loading && b == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
                b == null -> Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Hesap alınamadı. Bağlantınızı kontrol edip tekrar deneyin.", style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
                    OutlinedButton(onClick = { load() }, modifier = Modifier.heightIn(min = 48.dp).testTag("bill_retry")) { Text("Tekrar dene", style = MaterialTheme.typography.labelLarge) }
                }
                b.siparisler.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.TopCenter) {
                    Text("Masada açık sipariş yok.", style = MaterialTheme.typography.bodyLarge, color = TextSecondary, modifier = Modifier.testTag("bill_empty"))
                }
                else -> {
                    LazyColumn(
                        Modifier.weight(1f).testTag("bill_list"),
                        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (b.uyarilar.isNotEmpty()) item { BillWarnings(b.uyarilar) }
                        items(b.siparisler, key = { it.orderId }) { o -> BillOrderCard(o) }
                    }
                    BillFooter(b.toplamKurus, yontem, { yontem = it }, sending) { confirmPay = true }
                }
            }
        }
    }

    if (confirmPay) {
        val b = bill
        ConfirmActionDialog(
            title = "Ödeme alındı mı?",
            message = "$masaAd hesabı ${b?.let { Money.format(it.toplamKurus) } ?: ""} · ${BillApi.PAYMENT_METHODS.firstOrNull { it.first == yontem }?.second ?: yontem} olarak kapatılacak. Bu işlem geri alınamaz.",
            confirmLabel = "Ödendi, kapat", destructive = false, tagPrefix = "bill_pay_confirm",
            onConfirm = { confirmPay = false; pay(false) },
            onDismiss = { confirmPay = false }
        )
    }

    confirm?.let { ws ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Yine de kapatılsın mı?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ws.forEach { Text("• " + BillApi.warningText(it), style = MaterialTheme.typography.bodyLarge) }
                    Text("Açık fişler iptal edilmez; mutfak/bar hazırlamaya devam eder.", style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = { confirm = null; pay(true) }, modifier = Modifier.heightIn(min = 48.dp).testTag("bill_force")) { Text("Ödendi, kapat") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Vazgeç") } },
            containerColor = DarkSurface
        )
    }
}

@Composable
private fun BillStrip(text: String, bg: androidx.compose.ui.graphics.Color, tag: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge,
        // Kırmızı zeminde koyu metin AA altı (2.6:1); açık metin kullanılır.
        color = if (bg == StatusRedText) BrandOffWhite else DarkBg,
        modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = text }.testTag(tag)
    )
}

@Composable
private fun BillWarnings(ws: List<BillApi.Warning>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface), border = BorderStroke(2.dp, StatusAmber),
        shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().testTag("bill_warnings")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ws.forEach { Text("⚠ " + BillApi.warningText(it), style = MaterialTheme.typography.bodyLarge, color = StatusAmber) }
        }
    }
}

@Composable
private fun BillOrderCard(o: BillApi.Order) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(if (o.fiyatFarkUyari) 2.dp else 1.dp, if (o.fiyatFarkUyari) StatusAmber else BorderColor),
        shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().testTag("bill_order_${o.orderId}")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(BillApi.orderTitle(o), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.semantics { heading() })
            Text(BillApi.priceNote(o), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            if (o.fiyatFarkUyari) {
                Text("⚠ Fiyat farkı: WP fiyatı menüden %50'den fazla farklı", style = MaterialTheme.typography.bodyMedium, color = StatusAmber,
                    modifier = Modifier.testTag("bill_price_warning_${o.orderId}"))
            }
            o.kalemler.forEach { l ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(BillApi.lineTitle(l) + if (l.iptal) " · İptal" else "", style = MaterialTheme.typography.bodyLarge,
                            color = if (l.iptal) TextSecondary else TextPrimary,
                            textDecoration = if (l.iptal) TextDecoration.LineThrough else null)
                        if (l.ekstraAdlar.isNotEmpty()) Text(l.ekstraAdlar.joinToString { "+ $it" }, style = MaterialTheme.typography.bodyMedium, color = BrandGoldLight)
                        if (l.not.isNotBlank()) Text("Not: ${l.not}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                    Text(Money.format(l.tutarKurus), style = MaterialTheme.typography.bodyLarge, color = if (l.iptal) TextSecondary else TextPrimary)
                }
            }
            HorizontalDivider(color = BorderColor)
            Row(Modifier.fillMaxWidth()) {
                Text("Ara toplam", style = MaterialTheme.typography.bodyLarge, color = TextSecondary, modifier = Modifier.weight(1f))
                Text(Money.format(o.toplamKurus), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }
        }
    }
}

@Composable
private fun BillFooter(toplamKurus: Long, yontem: String, onYontem: (String) -> Unit, sending: Boolean, onPay: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(DarkSurface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Genel toplam", style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
            Text(Money.format(toplamKurus), style = MaterialTheme.typography.headlineSmall, color = BrandGold, modifier = Modifier.testTag("bill_total"))
        }
        FilterButtonRow {
            BillApi.PAYMENT_METHODS.forEach { (id, label) -> FilterTabButton(label, yontem == id, { onYontem(id) }, "bill_method_$id") }
        }
        Button(
            onClick = onPay, enabled = !sending,
            colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = DarkBg),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("bill_pay")
        ) {
            if (sending) CircularProgressIndicator(Modifier.size(24.dp), color = DarkBg, strokeWidth = 2.dp)
            else Text("Ödendi", style = MaterialTheme.typography.labelLarge)
        }
    }
}
