package com.example.ui

import com.example.utils.CallStatus
import com.example.utils.FormatUtils
import com.example.utils.RelativeTime

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel

// --- TAB 2: CALL HISTORY (Manager & Admin) ---
@Composable
fun CallHistoryTab(viewModel: AppViewModel) {
    val context = LocalContext.current
    val pagedCalls by viewModel.historyCalls.collectAsStateWithLifecycle()
    val historyLoading by viewModel.historyLoading.collectAsStateWithLifecycle()
    val userBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()

    var activeFilter by remember { mutableStateOf(StaffDateFilter.TODAY) }
    var showCustomDatePickerDialog by remember { mutableStateOf(false) }

    var customStartCal by remember {
        mutableStateOf(java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        })
    }

    var customEndCal by remember {
        mutableStateOf(java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 23)
            set(java.util.Calendar.MINUTE, 59)
            set(java.util.Calendar.SECOND, 59)
            set(java.util.Calendar.MILLISECOND, 999)
        })
    }

    val customRangeStr = remember(customStartCal, customEndCal) {
        val startFormatted = java.text.SimpleDateFormat("d MMM", java.util.Locale.forLanguageTag("tr")).format(customStartCal.time)
        val endFormatted = java.text.SimpleDateFormat("d MMM", java.util.Locale.forLanguageTag("tr")).format(customEndCal.time)
        "$startFormatted – $endFormatted"
    }

    val (rangeStartMs, rangeEndMs) = remember(activeFilter, customStartCal, customEndCal) {
        when (activeFilter) {
            StaffDateFilter.TODAY -> {
                val cal = java.util.Calendar.getInstance()
                cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
                cal.set(java.util.Calendar.MINUTE, 0)
                cal.set(java.util.Calendar.SECOND, 0)
                cal.set(java.util.Calendar.MILLISECOND, 0)
                Pair(cal.timeInMillis, Long.MAX_VALUE)
            }
            StaffDateFilter.WEEK -> {
                val cal = java.util.Calendar.getInstance()
                cal.firstDayOfWeek = java.util.Calendar.MONDAY
                cal.set(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.MONDAY)
                cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
                cal.set(java.util.Calendar.MINUTE, 0)
                cal.set(java.util.Calendar.SECOND, 0)
                cal.set(java.util.Calendar.MILLISECOND, 0)
                if (cal.timeInMillis > System.currentTimeMillis()) {
                    cal.add(java.util.Calendar.DAY_OF_MONTH, -7)
                }
                Pair(cal.timeInMillis, Long.MAX_VALUE)
            }
            StaffDateFilter.MONTH -> {
                val cal = java.util.Calendar.getInstance()
                cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
                cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
                cal.set(java.util.Calendar.MINUTE, 0)
                cal.set(java.util.Calendar.SECOND, 0)
                cal.set(java.util.Calendar.MILLISECOND, 0)
                Pair(cal.timeInMillis, Long.MAX_VALUE)
            }
            StaffDateFilter.CUSTOM -> {
                Pair(customStartCal.timeInMillis, customEndCal.timeInMillis)
            }
        }
    }

    // Sunucuda sayfalı (50'şer, createdAt'e göre en yeniden eskiye); filtre değişince baştan.
    LaunchedEffect(userBranchId, rangeStartMs, rangeEndMs) {
        viewModel.loadCallHistoryPage(userBranchId, rangeStartMs, rangeEndMs, reset = true)
    }
    val historyCalls = pagedCalls
    val historyListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = historyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= historyListState.layoutInfo.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, historyCalls.size) {
        if (nearEnd && historyCalls.isNotEmpty()) {
            viewModel.loadCallHistoryPage(userBranchId, rangeStartMs, rangeEndMs, reset = false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.padding(bottom = 12.dp)) {
            Text(
                text = "Çağrı Geçmişi",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = "Seçilen filtredeki tüm onaylanmış ve iptal edilmiş çağrılar saklanır",
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }

        // Date Filter Buttons
        FilterButtonRow(modifier = Modifier, spacing = 4.dp) {
            FilterTabButton(
                title = "Bugün",
                isSelected = activeFilter == StaffDateFilter.TODAY,
                onClick = { activeFilter = StaffDateFilter.TODAY },
                testTag = "call_history_filter_today"
            )
            FilterTabButton(
                title = "Bu Hafta",
                isSelected = activeFilter == StaffDateFilter.WEEK,
                onClick = { activeFilter = StaffDateFilter.WEEK },
                testTag = "call_history_filter_week"
            )
            FilterTabButton(
                title = "Bu Ay",
                isSelected = activeFilter == StaffDateFilter.MONTH,
                onClick = { activeFilter = StaffDateFilter.MONTH },
                testTag = "call_history_filter_month"
            )
            FilterTabButton(
                title = if (activeFilter == StaffDateFilter.CUSTOM) customRangeStr else "Tarih Seç",
                isSelected = activeFilter == StaffDateFilter.CUSTOM,
                onClick = { showCustomDatePickerDialog = true },
                testTag = "call_history_filter_custom"
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (historyCalls.isEmpty() && historyLoading) {
            Box(Modifier.fillMaxWidth().weight(1f).testTag("history_loading"), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = BrandGold)
            }
        } else if (historyCalls.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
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
                        text = "Bu aralıkta kayıt yok",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyLarge)
                }
            }
        } else {
            // Göreli zaman: dakikada bir yenilenir (liste yeniden çizimini gereksiz tetiklemez).
            var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) {
                while (true) {
                    kotlinx.coroutines.delay(60_000L)
                    nowMs = System.currentTimeMillis()
                }
            }

            LazyColumn(
                state = historyListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(historyCalls, key = { it.id }) { call ->
                    val isCancelled = CallStatus.isCancelled(call.durum)
                    val isSiparis = call.tip == "siparis"
                    val isHesap = call.tip == "hesap"

                    val islemTarihi = if (isCancelled) {
                        call.iptalAt?.toDate() ?: call.createdAt?.toDate()
                    } else {
                        call.onaylandiAt?.toDate() ?: call.createdAt?.toDate()
                    }
                    val tarihSaatStr = if (islemTarihi != null) RelativeTime.format(islemTarihi.time, nowMs) else "-"
                    val personName = if (isCancelled) {
                        call.iptalEdenAd.ifEmpty { "Personel" }
                    } else {
                        call.onaylayanAd.ifEmpty { "Personel" }
                    }

                    val iconVector = when {
                        isSiparis -> Icons.Default.Restaurant
                        isHesap -> Icons.AutoMirrored.Filled.ReceiptLong
                        else -> Icons.Default.Notifications
                    }
                    val typeColor = when {
                        isSiparis -> StatusGreenText
                        isHesap -> StatusAmber
                        else -> BrandGoldLight
                    }
                    val iconBg = typeColor.copy(alpha = 0.15f)
                    val iconTint = typeColor
                    val tipStr = when {
                        isSiparis -> "Sipariş (${call.items.size} ürün)"
                        isHesap -> "Hesap"
                        else -> "Garson"
                    }

                    var isExpanded by remember { mutableStateOf(false) }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = isSiparis && call.items.isNotEmpty()) {
                                ErrorUtils.safeUiAction(context) {
                                    isExpanded = !isExpanded
                                }
                            }
                            .testTag("history_call_card_${call.id}"),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Left Icon
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .background(iconBg, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = iconVector,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = tipStr,
                                            color = typeColor,
                                            style = MaterialTheme.typography.titleMedium)
                                        if (isCancelled) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .background(StatusRed.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "İptal",
                                                    color = StatusRedText,
                                                    style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                    Text(
                                        text = FormatUtils.formatMasaTitle(call.masaNo),
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.bodyMedium)

                                    Spacer(modifier = Modifier.height(4.dp))

                                    if (isCancelled) {
                                        Text(
                                            text = "$personName iptal etti — $tarihSaatStr",
                                            color = StatusRedText,
                                            style = MaterialTheme.typography.bodySmall)
                                        if (call.iptalNedeni.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "Neden: ${call.iptalNedeni}",
                                                color = TextSecondary,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = if (call.durum == CallStatus.ONAYLANDI) "$personName onayladı — $tarihSaatStr"
                                                else "${CallStatus.label(call.durum)} — $tarihSaatStr",
                                            color = TextSecondary,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }

                                if (isSiparis && call.items.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = "Detay",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            if (isSiparis && isExpanded && call.items.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = TextSecondary.copy(alpha = 0.2f), thickness = 1.dp)
                                Spacer(modifier = Modifier.height(8.dp))

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    call.items.forEach { item ->
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = "• ${item.adet}x ${item.urunAdi}",
                                                color = TextPrimary,
                                                style = MaterialTheme.typography.bodyMedium)

                                            val hasError = item.ceviri_hata == true
                                            val noteToShow = if (hasError) {
                                                item.notOrijinal
                                            } else {
                                                item.notTr.takeIf { !it.isNullOrEmpty() } ?: item.notOrijinal
                                            }

                                            if (!noteToShow.isNullOrEmpty()) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(start = 12.dp)
                                                ) {
                                                    Text(
                                                        text = "Not: $noteToShow",
                                                        color = TextSecondary,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                                    )
                                                    if (hasError) {
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = "(çevrilemedi)",
                                                            color = StatusAmber,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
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
        }
    }

    if (showCustomDatePickerDialog) {
        CustomDateRangePickerDialog(
            initialStartCal = customStartCal,
            initialEndCal = customEndCal,
            onDismiss = { showCustomDatePickerDialog = false },
            onConfirm = { startCal, endCal ->
                customStartCal = startCal
                customEndCal = endCal
                activeFilter = StaffDateFilter.CUSTOM
                showCustomDatePickerDialog = false
            }
        )
    }
}
