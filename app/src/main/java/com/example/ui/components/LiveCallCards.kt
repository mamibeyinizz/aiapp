package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag as semanticsTestTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.Call
import com.example.ui.theme.*
import com.example.utils.CallStatus
import com.example.utils.FormatUtils
import com.example.utils.LiveCalls
import com.example.utils.UrgencyLevel
import com.example.utils.urgencyLevel

// Canlı çağrı kartları (garson ve müdür aynı NotificationsTab'dan kullanır).
// Süre: tek zamanlayıcı NotificationsTab'da; kartlarda LaunchedEffect/ticker/sonsuz animasyon YOK.
// Metin rolleri: headlineSmall (masa), bodyMedium (tip/gövde), labelMedium (rozet/durum), labelLarge (eylem).

private val ActionMinHeight = 48.dp

private fun typeIcon(tip: String): ImageVector = when (tip) {
    "siparis" -> Icons.Default.ShoppingCart
    "hesap" -> Icons.Default.Receipt
    else -> Icons.Default.RoomService
}

/** Aktif (bekleyen) veya işlenmiş çağrı kartı. */
@Composable
fun LiveCallCard(
    call: Call,
    now: LongState,
    onApprove: (Call) -> Unit,
    onCancel: (Call) -> Unit,
) {
    if (CallStatus.isHandled(call.durum)) {
        HandledCallCard(call)
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.dp, BorderColor),
            shape = RoundedCornerShape(16.dp)
        ) {
            PendingCallContent(call, now, showMasa = true, onApprove = onApprove, onCancel = onCancel)
        }
    }
}

/** Aynı masanın birden fazla bekleyen çağrısı: masa başlığı bir kez, her çağrı kendi tip/süre/Onayla'sıyla. */
@Composable
fun LiveCallGroupCard(
    masaNo: String,
    calls: List<Call>,
    now: LongState,
    onApprove: (Call) -> Unit,
    onCancel: (Call) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("call_group_$masaNo"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, BorderColor),
        shape = RoundedCornerShape(16.dp)
    ) {
        // Toplu onay yalnızca sipariş DIŞI çağrılar için (sipariş onayı fiş üretir; tek tek bakılmalı).
        // Her çağrı mevcut onay yoluyla ayrı yazılır; çift dokunma koruması onApprove'daki kümede.
        val bulk = remember(calls) { LiveCalls.bulkApprovable(calls) }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = FormatUtils.formatMasaTitle(masaNo),
                color = TextPrimary,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
            if (bulk.size >= 2) {
                TextButton(
                    onClick = { bulk.forEach(onApprove) },
                    colors = ButtonDefaults.textButtonColors(contentColor = BrandGoldLight),
                    modifier = Modifier.heightIn(min = ActionMinHeight).testTag("approve_all_$masaNo")
                ) {
                    Text("Tümünü onayla", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        calls.forEach { call ->
            HorizontalDivider(color = BorderColor, thickness = 1.dp, modifier = Modifier.padding(top = 12.dp))
            PendingCallContent(
                call, now, showMasa = false, onApprove = onApprove, onCancel = onCancel,
                contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

/** Masa → tip (+ürün sayısı) → süre → eylem. */
@Composable
private fun PendingCallContent(
    call: Call,
    now: LongState,
    showMasa: Boolean,
    onApprove: (Call) -> Unit,
    onCancel: (Call) -> Unit,
    contentPadding: PaddingValues = PaddingValues(16.dp),
) {
    val masaTitle = FormatUtils.formatMasaTitle(call.masaNo)
    // Kart = TEK anlamsal birim ("Masa 5, hesap isteği, 3 dakikadır bekliyor, acil"). Açıklama lambdası
    // semantik oluşturulurken okunur: saniyelik tik kartı yeniden kompoze ETMEZ. Onayla/İptal kendi
    // tıklanabilir düğümleri olarak ayrı odaklanır.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("call_card_${call.id}")
            .semantics(mergeDescendants = true) {
                val waitMs = (now.longValue - (call.createdAt?.toDate()?.time ?: now.longValue)).coerceAtLeast(0L)
                contentDescription = LiveCalls.cardDescription(masaTitle, call, waitMs)
            }
            .padding(contentPadding)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (showMasa) {
                    Text(
                        text = FormatUtils.formatMasaTitle(call.masaNo),
                        color = TextPrimary,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                CallTypeLine(call, emphasized = true)
            }
            Spacer(modifier = Modifier.width(8.dp))
            WaitBadge(createdAtMs = call.createdAt?.toDate()?.time, now = now)
        }

        if (call.tip == "siparis" && call.items.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = BorderColor, thickness = 1.dp)
            Spacer(modifier = Modifier.height(10.dp))
            CallItemsBody(call)
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (call.tip == "siparis") {
                // İkincil eylem: iptal (neden soran onay diyaloğu NotificationsTab'da).
                OutlinedButton(
                    onClick = { onCancel(call) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusRedText),
                    border = BorderStroke(1.dp, StatusRed.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = ActionMinHeight).testTag("cancel_button_${call.id}")
                ) {
                    Text("İptal", style = MaterialTheme.typography.labelLarge)
                }
            }
            // Birincil eylem: geniş Onayla.
            // Altın dolgu: kartın tek birincil eylemi, yüzeyden net ayrışır (koyu yeşil metin ~7:1 kontrast).
            Button(
                onClick = { onApprove(call) },
                colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = BrandDeepForest),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = ActionMinHeight)
                    .testTag("approve_button_${call.id}")
            ) {
                Text("Onayla", style = MaterialTheme.typography.labelLarge, color = BrandDeepForest)
            }
        }
    }
}

/** [emphasized]: bekleyen çağrıda masanın ne istediği kartın ana bilgisidir (süre rozetinden baskın). */
@Composable
private fun CallTypeLine(call: Call, emphasized: Boolean = false) {
    val count = if (call.tip == "siparis") LiveCalls.productCount(call) else 0L
    val text = if (call.tip == "siparis" && count > 0) "${LiveCalls.typeLabel(call.tip)} · $count ürün"
    else LiveCalls.typeLabel(call.tip)
    val color = if (emphasized) TextPrimary else TextSecondary
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(typeIcon(call.tip), contentDescription = null, tint = color, modifier = Modifier.size(if (emphasized) 20.dp else 16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = color,
            style = if (emphasized) MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            else MaterialTheme.typography.bodyMedium
        )
    }
}

/**
 * Canlı bekleme süresi rozeti (tabular rakam). Renk TEK BAŞINA değil:
 * dikkat → saat ikonu, acil → ünlem ikonu + anlamsal açıklama ("Acil, 4 dakikadır bekliyor").
 */
@Composable
private fun WaitBadge(createdAtMs: Long?, now: LongState) {
    // `now` YALNIZCA burada okunur: saniyelik tikte yalnızca rozet yeniden çizilir (kart ve liste değil).
    val waitMs = (now.longValue - (createdAtMs ?: now.longValue)).coerceAtLeast(0L)
    val level = urgencyLevel(waitMs)
    val tint = when (level) {
        UrgencyLevel.NORMAL -> TextSecondary
        UrgencyLevel.ATTENTION -> StatusAmber
        UrgencyLevel.URGENT -> StatusRed
    }
    val borderColor = if (level == UrgencyLevel.NORMAL) BorderColor else tint.copy(alpha = 0.6f)
    Surface(
        color = BrandSecondaryForest,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = LiveCalls.waitDescription(waitMs)
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        ) {
            when (level) {
                UrgencyLevel.ATTENTION -> Icon(Icons.Default.Schedule, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                UrgencyLevel.URGENT -> Icon(Icons.Default.PriorityHigh, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                UrgencyLevel.NORMAL -> Unit
            }
            if (level != UrgencyLevel.NORMAL) Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = LiveCalls.formatWaitBadge(waitMs),
                color = tint,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun CallItemsBody(call: Call) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        call.items.forEach { item ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "• ${item.adet}x ${item.urunAdi}",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
                val hasError = item.ceviri_hata == true
                val noteToShow = if (hasError) item.notOrijinal
                else item.notTr.takeIf { !it.isNullOrEmpty() } ?: item.notOrijinal
                if (!noteToShow.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp)) {
                        Text(
                            text = "Not: $noteToShow",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic
                        )
                        if (hasError) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "(çevrilemedi)",
                                color = StatusAmber,
                                style = MaterialTheme.typography.labelMedium,
                                fontStyle = FontStyle.Italic
                            )
                        }
                    }
                }
            }
        }
    }
}

/** İşlenmiş/iptal çağrı: soluk görünüm + durum etiketi; aciliyet yok. */
@Composable
private fun HandledCallCard(call: Call) {
    val isApproved = CallStatus.isProcessed(call.durum)
    val accent = if (isApproved) StatusGreen else StatusRed
    val description = LiveCalls.handledDescription(FormatUtils.formatMasaTitle(call.masaNo), call)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                semanticsTestTag = "call_card_${call.id}"
                contentDescription = description
            },
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = FormatUtils.formatMasaTitle(call.masaNo),
                        color = TextPrimary,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    CallTypeLine(call)
                    if (!isApproved && call.iptalNedeni.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Neden: ${call.iptalNedeni}",
                            color = StatusRedText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (isApproved) {
                    val who = call.onaylayanAd.ifEmpty { "Personel" }
                    Text(
                        text = if (call.durum == CallStatus.ONAYLANDI) "✓ $who onayladı"
                        else "✓ ${CallStatus.label(call.durum)}",
                        color = StatusGreenText,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("approved_text_${call.id}")
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("cancelled_text_${call.id}")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = StatusRedText, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("İptal", color = StatusRedText, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
