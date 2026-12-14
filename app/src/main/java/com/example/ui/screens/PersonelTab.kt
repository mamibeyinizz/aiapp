package com.example.ui

import com.example.viewmodel.WORDPRESS_BASE_URL
import com.example.utils.FormatUtils
import com.example.utils.ShiftDateTimeUtils

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.LocationUtils
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.ApprovedCallInfo
import com.example.viewmodel.AppViewModel
import com.example.viewmodel.LoginState
import com.google.firebase.Timestamp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

    DisposableEffect(branchId) {
        if (branchId.isNotEmpty()) {
            viewModel.startBranchActiveShiftsListener(branchId)
            val reg = viewModel.getWaitersForBranch(branchId) { loaded ->
                waiters = loaded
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
        Text(
            text = "Personel Canlı Durumu",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        if (waiters.isEmpty()) {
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
                        fontSize = 14.sp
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
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Text(
                                    text = "@${u.kullaniciAdi}",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            // Live Status Badge
                            val (badgeBg, badgeBorder, badgeText, badgeIcon) = when {
                                activeShift != null && activeShift.molada -> {
                                    Quadruple(
                                        StatusAmber.copy(alpha = 0.15f),
                                        StatusAmber,
                                        "🟠 Molada",
                                        StatusAmber
                                    )
                                }
                                activeShift != null && !activeShift.molada -> {
                                    Quadruple(
                                        StatusGreen.copy(alpha = 0.15f),
                                        StatusGreen,
                                        "🟢 Vardiyada",
                                        StatusGreen
                                    )
                                }
                                else -> {
                                    Quadruple(
                                        DarkBg,
                                        TextSecondary.copy(alpha = 0.3f),
                                        "⚫ Çevrimdışı",
                                        TextSecondary
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .background(badgeBg, RoundedCornerShape(20.dp))
                                    .border(1.dp, badgeBorder, RoundedCornerShape(20.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = badgeText,
                                    color = badgeIcon,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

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
        if (totalGrossMs > 0) ShiftDateTimeUtils.formatDurationDetailed(totalGrossMs) else "0 saniye"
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
        if (totalBreakMs > 0) ShiftDateTimeUtils.formatDurationDetailed(totalBreakMs) else "0 saniye"
    }

    val totalNetMs = remember(totalGrossMs, totalBreakMs) {
        (totalGrossMs - totalBreakMs).coerceAtLeast(0L)
    }
    val totalNetStr = remember(totalNetMs) {
        if (totalNetMs > 0) ShiftDateTimeUtils.formatDurationDetailed(totalNetMs) else "0 saniye"
    }

    var showGarsonPasswordDialog by remember { mutableStateOf(false) }

    if (showGarsonPasswordDialog) {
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
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "@${garson.kullaniciAdi} — Vardiya Kayıtları",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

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

        Spacer(modifier = Modifier.height(12.dp))

        // 4 Filter Tabs (Bugün, Bu Hafta, Bu Ay, Tarih Seç)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterTabButton(
                title = "Bugün",
                isSelected = activeFilter == StaffDateFilter.TODAY,
                onClick = { activeFilter = StaffDateFilter.TODAY },
                testTag = "filter_today",
                modifier = Modifier.weight(1f)
            )
            FilterTabButton(
                title = "Bu Hafta",
                isSelected = activeFilter == StaffDateFilter.WEEK,
                onClick = { activeFilter = StaffDateFilter.WEEK },
                testTag = "filter_week",
                modifier = Modifier.weight(1f)
            )
            FilterTabButton(
                title = "Bu Ay",
                isSelected = activeFilter == StaffDateFilter.MONTH,
                onClick = { activeFilter = StaffDateFilter.MONTH },
                testTag = "filter_month",
                modifier = Modifier.weight(1f)
            )
            FilterTabButton(
                title = if (activeFilter == StaffDateFilter.CUSTOM) customRangeStr else "Tarih Seç",
                isSelected = activeFilter == StaffDateFilter.CUSTOM,
                onClick = {
                    showCustomDatePickerDialog = true
                },
                testTag = "filter_custom",
                modifier = Modifier.weight(1.2f)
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
                    fontSize = 14.sp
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
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                }

                                val (badgeBg, badgeTextColor) = when {
                                    timesDisplay.durationStr == "Veri eksik" -> Pair(StatusRed.copy(alpha = 0.15f), StatusRed)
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
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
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
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.width(55.dp)
                                )
                                Text(
                                    text = timesDisplay.girisStr,
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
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
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.width(55.dp)
                                )
                                Text(
                                    text = timesDisplay.cikisStr,
                                    color = if (timesDisplay.cikisStr == "Veri eksik") StatusRed else if (timesDisplay.cikisStr == "Devam ediyor") StatusAmber else TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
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
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.width(55.dp)
                                )
                                Text(
                                    text = timesDisplay.durationStr,
                                    color = if (timesDisplay.durationStr == "Veri eksik") StatusRed else if (timesDisplay.durationStr == "Devam ediyor") StatusAmber else BrandGoldLight,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // Breaks sub-items
                            if (breaks.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = TextSecondary.copy(alpha = 0.2f))
                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = "Molalar:",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )

                                breaks.forEach { b ->
                                    val breakDisplay = ShiftDateTimeUtils.formatBreakDisplay(b.baslangic, b.bitis)
                                    Row(
                                        modifier = Modifier.padding(start = 6.dp, top = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "• $breakDisplay",
                                            color = StatusAmber,
                                            fontSize = 12.sp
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
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Toplam Çalışma Süresi (Brüt):", color = TextSecondary, fontSize = 13.sp)
                    Text(text = totalGrossStr, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Toplam Mola Süresi:", color = TextSecondary, fontSize = 13.sp)
                    Text(text = totalBreakStr, color = StatusAmber, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Net Çalışma Süresi:", color = TextSecondary, fontSize = 13.sp)
                    Text(text = totalNetStr, color = BrandGoldLight, fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
