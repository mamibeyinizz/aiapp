package com.example.ui

import com.example.utils.ShiftDateTimeUtils

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel

enum class StaffDateFilter {
    TODAY, WEEK, MONTH, CUSTOM
}

@Composable
fun PersonelTab(
    viewModel: AppViewModel,
    targetBranchId: String? = null,
    modifier: Modifier = Modifier
) {
    val defaultBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val branchId = targetBranchId ?: defaultBranchId
    var selectedGarson by remember { mutableStateOf<User?>(null) }

    Box(modifier = modifier.fillMaxSize().background(DarkBg)) {
        if (selectedGarson == null) {
            PersonelListContent(
                viewModel = viewModel,
                branchId = branchId,
                onGarsonClick = { garson -> selectedGarson = garson }
            )
        } else {
            GarsonShiftDetailContent(
                viewModel = viewModel,
                garson = selectedGarson!!,
                onBackClick = { selectedGarson = null }
            )
        }
    }
}

@Composable
fun PersonelListContent(
    viewModel: AppViewModel,
    branchId: String,
    onGarsonClick: (User) -> Unit
) {
    val context = LocalContext.current
    val branchActiveShifts by viewModel.branchActiveShifts.collectAsStateWithLifecycle()
    var waiters by remember { mutableStateOf<List<User>>(emptyList()) }
    var waitersLoaded by remember(branchId) { mutableStateOf(false) }

    // Süre etiketleri dakika çözünürlüğünde: ekran başına TEK zamanlayıcı (30 sn), değer yalnızca rozet yaprağında okunur.
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            now.longValue = System.currentTimeMillis()
        }
    }

    DisposableEffect(branchId) {
        if (branchId.isNotEmpty()) {
            viewModel.startBranchActiveShiftsListener(branchId)
            val reg = viewModel.getWaitersForBranch(branchId) { loaded ->
                waiters = loaded
                waitersLoaded = true
            }
            onDispose {
                reg.remove()
                viewModel.stopBranchActiveShiftsListener()
            }
        } else {
            onDispose {}
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        if (!waitersLoaded && waiters.isEmpty() && branchId.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = BrandGold)
            }
        } else if (waiters.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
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
                        text = "Şubede kayıtlı garson bulunamadı.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(waiters, key = { it.uid }) { u ->
                    val activeShift = branchActiveShifts[u.uid]

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("personel_item_${u.uid}")
                            .clickable {
                                ErrorUtils.safeUiAction(context) {
                                    onGarsonClick(u)
                                }
                            },
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Avatar Icon
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .background(BrandGreenHover, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = BrandOffWhite,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = u.ad.ifEmpty { u.kullaniciAdi },
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = com.example.utils.IsletmeKodu.kartEtiketi(u.kullaniciAdi, u.isletmeKodu),
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            PersonelStatusBadge(activeShift = activeShift, now = now)
                        }
                    }
                }
            }
        }
    }
}

/** Rozet metni + (vardiyadaysa) geçen süre. Ekranda ve TalkBack açıklamasında aynı metin kullanılır. */
internal fun personelStatusText(activeShift: Shift?, nowMs: Long): Pair<String, String?> {
    val onBreak = activeShift?.molada == true
    val text = when {
        activeShift == null -> "Vardiyada değil"
        onBreak -> ShiftDateTimeUtils.staffBreakLabel(activeShift.molaBaslangic, nowMs)
        else -> "Vardiyada"
    }
    val elapsed = if (activeShift != null && !onBreak) ShiftDateTimeUtils.staffShiftElapsed(activeShift.baslangic, nowMs) else null
    return text to elapsed
}

/**
 * Canlı durum rozeti + altında süre (veri zaten dinleniyor: shifts.baslangic / molaBaslangic; yeni sorgu yok).
 * Vardiyada: yeşil rozet + "2 sa 15 dk"; Molada: amber rozet "Molada · 5 dk"; değil: soluk rozet.
 * Zaman yalnızca bu yaprakta okunur (liste yeniden çizilmez).
 */
@Composable
internal fun PersonelStatusBadge(activeShift: Shift?, now: androidx.compose.runtime.LongState) {
    val onBreak = activeShift?.molada == true
    val (badgeBg, badgeBorder, badgeTextColor) = when {
        activeShift == null -> Triple(DarkBg, TextSecondary.copy(alpha = 0.3f), TextSecondary)
        onBreak -> Triple(StatusAmber.copy(alpha = 0.15f), StatusAmber, StatusAmber)
        else -> Triple(StatusGreen.copy(alpha = 0.15f), StatusGreen, StatusGreenText)
    }
    val (badgeText, elapsed) = personelStatusText(activeShift, now.longValue)

    // Rozet + geçen süre tek duyuru: "Vardiyada, 3 sa 12 dk" (renk/nokta tek başına bilgi taşımaz).
    Column(horizontalAlignment = Alignment.End, modifier = Modifier.semantics(mergeDescendants = true) {}.testTag("personel_status_badge")) {
        Box(
            modifier = Modifier
                .background(badgeBg, RoundedCornerShape(20.dp))
                .border(1.dp, badgeBorder, RoundedCornerShape(20.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Emoji/⚫ Inter'de yok: durum noktası vektör daire (renk + metin birlikte).
                Box(modifier = Modifier.size(8.dp).background(badgeBorder.copy(alpha = 1f), CircleShape))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = badgeText,
                    color = badgeTextColor,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        if (elapsed != null) {
            Text(
                text = elapsed,
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 2.dp, end = 4.dp).testTag("personel_shift_elapsed")
            )
        }
    }
}

@Composable
fun GarsonShiftDetailContent(
    viewModel: AppViewModel,
    garson: User,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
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

    var shiftsWithBreaks by remember { mutableStateOf<List<ShiftWithBreaks>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    DisposableEffect(garson.uid) {
        val reg = viewModel.listenGarsonShiftsWithBreaks(garson.uid) { list ->
            shiftsWithBreaks = list
            isLoading = false
        }
        onDispose {
            reg.remove()
        }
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

    val filteredShifts = remember(shiftsWithBreaks, rangeStartMs, rangeEndMs) {
        shiftsWithBreaks.filter { item ->
            val startMs = item.shift.baslangic?.toDate()?.time ?: 0L
            startMs in rangeStartMs..rangeEndMs
        }
    }

    // Total summary calculations strictly from valid timestamps
    val validShifts = remember(filteredShifts) {
        filteredShifts.filter { item ->
            val start = item.shift.baslangic?.toDate()?.time
            val end = item.shift.bitis?.toDate()?.time
            start != null && end != null && end >= start && (end - start) <= ShiftDateTimeUtils.MAX_VALID_SHIFT_DURATION_MS
        }
    }

    val totalGrossMs = remember(validShifts) {
        validShifts.sumOf { item ->
            val start = item.shift.baslangic!!.toDate().time
            val end = item.shift.bitis!!.toDate().time
            end - start
        }
    }
    val totalGrossStr = remember(totalGrossMs) {
        ShiftDateTimeUtils.formatReportTotal(totalGrossMs)
    }

    val totalBreakMs = remember(filteredShifts) {
        filteredShifts.sumOf { item ->
            item.breaks.sumOf { mola ->
                val start = mola.baslangic?.toDate()?.time
                val end = mola.bitis?.toDate()?.time
                if (start != null && end != null && end >= start && (end - start) <= 24 * 3600 * 1000L) {
                    end - start
                } else 0L
            }
        }
    }
    val totalBreakStr = remember(totalBreakMs) {
        ShiftDateTimeUtils.formatReportTotal(totalBreakMs)
    }

    val totalNetMs = remember(totalGrossMs, totalBreakMs) {
        (totalGrossMs - totalBreakMs).coerceAtLeast(0L)
    }
    val totalNetStr = remember(totalNetMs) {
        ShiftDateTimeUtils.formatReportTotal(totalNetMs)
    }

    var showGarsonPasswordDialog by remember { mutableStateOf(false) }

    if (com.example.utils.FeatureFlags.PASSWORD_UPDATE_ENABLED && showGarsonPasswordDialog) {
        UserPasswordDialog(
            user = garson,
            viewModel = viewModel,
            onDismiss = { showGarsonPasswordDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Back Header with Staff Info and Password Management button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = {
                        ErrorUtils.safeUiAction(context) {
                            onBackClick()
                        }
                    },
                    modifier = Modifier.testTag("back_to_personel_list")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Geri",
                        tint = BrandOffWhite
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column {
                    Text(
                        text = garson.ad.ifEmpty { garson.kullaniciAdi },
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${com.example.utils.IsletmeKodu.kartEtiketi(garson.kullaniciAdi, garson.isletmeKodu)} — Vardiya Kayıtları",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (com.example.utils.FeatureFlags.PASSWORD_UPDATE_ENABLED) {
                IconButton(
                    onClick = { showGarsonPasswordDialog = true },
                    modifier = Modifier.testTag("garson_detail_password_btn_${garson.uid}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = "Şifre Yönetimi",
                        tint = BrandGoldLight
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 4 Filter Tabs (Bugün, Bu Hafta, Bu Ay, Tarih Seç)
        FilterButtonRow(modifier = Modifier, spacing = 4.dp) {
            FilterTabButton(
                title = "Bugün",
                isSelected = activeFilter == StaffDateFilter.TODAY,
                onClick = { activeFilter = StaffDateFilter.TODAY },
                testTag = "filter_today"
            )
            FilterTabButton(
                title = "Bu Hafta",
                isSelected = activeFilter == StaffDateFilter.WEEK,
                onClick = { activeFilter = StaffDateFilter.WEEK },
                testTag = "filter_week"
            )
            FilterTabButton(
                title = "Bu Ay",
                isSelected = activeFilter == StaffDateFilter.MONTH,
                onClick = { activeFilter = StaffDateFilter.MONTH },
                testTag = "filter_month"
            )
            FilterTabButton(
                title = if (activeFilter == StaffDateFilter.CUSTOM) customRangeStr else "Tarih Seç",
                isSelected = activeFilter == StaffDateFilter.CUSTOM,
                onClick = {
                    showCustomDatePickerDialog = true
                },
                testTag = "filter_custom"
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = BrandGold)
            }
        } else if (filteredShifts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Seçili tarih aralığında çalışma kaydı bulunamadı.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(filteredShifts, key = { it.shift.id }) { item ->
                    val shift = item.shift
                    val breaks = item.breaks
                    val isOpen = shift.durum == "acik" || (shift.bitis == null && shift.baslangic != null)

                    val dateHeaderStr = ShiftDateTimeUtils.formatShiftHeaderDate(shift.baslangic)
                    val timesDisplay = ShiftDateTimeUtils.formatShiftTimes(
                        start = shift.baslangic,
                        end = shift.bitis,
                        isOpen = isOpen
                    )

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("shift_card_${shift.id}"),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            // Date header & Gross time badge
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CalendarToday,
                                        contentDescription = null,
                                        tint = BrandGoldLight,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = dateHeaderStr,
                                        color = BrandOffWhite,
                                        style = MaterialTheme.typography.labelLarge)
                                }

                                val (badgeBg, badgeTextColor) = when {
                                    timesDisplay.issue != ShiftDateTimeUtils.ShiftIssue.NONE -> Pair(StatusRed.copy(alpha = 0.15f), StatusRedText)
                                    timesDisplay.durationStr == "Devam ediyor" -> Pair(StatusAmber.copy(alpha = 0.15f), StatusAmber)
                                    else -> Pair(BrandGreenHover, BrandGoldLight)
                                }

                                Box(
                                    modifier = Modifier
                                        .background(badgeBg, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = timesDisplay.durationStr,
                                        color = badgeTextColor,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Giriş Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Giriş: ",
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.widthIn(min = 55.dp)
                                )
                                Text(
                                    text = timesDisplay.girisStr,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.labelMedium)
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            // Çıkış Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Çıkış: ",
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.widthIn(min = 55.dp)
                                )
                                Text(
                                    text = timesDisplay.cikisStr,
                                    color = if (timesDisplay.issue == ShiftDateTimeUtils.ShiftIssue.NO_EXIT) StatusRedText else if (timesDisplay.cikisStr == "Devam ediyor") StatusAmber else TextPrimary,
                                    style = MaterialTheme.typography.labelMedium)
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            // Toplam Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Toplam: ",
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.widthIn(min = 55.dp)
                                )
                                Text(
                                    text = timesDisplay.durationStr,
                                    color = if (timesDisplay.issue != ShiftDateTimeUtils.ShiftIssue.NONE) StatusRedText else if (timesDisplay.durationStr == "Devam ediyor") StatusAmber else BrandGoldLight,
                                    style = MaterialTheme.typography.labelMedium)
                            }

                            // Breaks sub-items
                            if (breaks.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = TextSecondary.copy(alpha = 0.2f))
                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = "Molalar:",
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelMedium)

                                breaks.forEach { b ->
                                    val breakDisplay = ShiftDateTimeUtils.formatBreakDisplay(b.baslangic, b.bitis)
                                    Row(
                                        modifier = Modifier.padding(start = 6.dp, top = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "• $breakDisplay",
                                            color = StatusAmber,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Summary Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .testTag("summary_card"),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.dp, BorderColor),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Text(
                    text = "Aralık Özet Bilgisi (${when (activeFilter) {
                        StaffDateFilter.TODAY -> "Bugün"
                        StaffDateFilter.WEEK -> "Bu Hafta"
                        StaffDateFilter.MONTH -> "Bu Ay"
                        StaffDateFilter.CUSTOM -> customRangeStr
                    }})",
                    color = BrandOffWhite,
                    style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(8.dp))
                val excludedShifts = filteredShifts.size - validShifts.size
                if (excludedShifts > 0) {
                    Text(
                        text = "$excludedShifts kayıt (devam eden veya süresi hatalı) toplama dahil edilmedi.",
                        color = StatusAmber,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 6.dp).testTag("summary_excluded_note")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Toplam Çalışma Süresi (Brüt):", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    Text(text = totalGrossStr, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Toplam Mola Süresi:", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    Text(text = totalBreakStr, color = StatusAmber, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Net Çalışma Süresi:", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    Text(text = totalNetStr, color = BrandGoldLight, style = MaterialTheme.typography.titleMedium)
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
