package com.example.ui

import com.example.utils.CallStatus
import com.example.utils.FormatUtils
import com.example.utils.ShiftDateTimeUtils

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.example.utils.LocationUtils
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// --- TAB 1: NOTIFICATIONS (Manager & Waiter Common) ---
@Composable
fun NotificationsTab(viewModel: AppViewModel) {
    val calls by viewModel.calls.collectAsStateWithLifecycle()
    val userBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val userRole by viewModel.userRole.collectAsStateWithLifecycle()
    val activeShift by viewModel.activeShift.collectAsStateWithLifecycle()
    val currentBranch by viewModel.currentBranch.collectAsStateWithLifecycle()
    val clearedTs by viewModel.clearedNotificationTimestamp.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }
    var cancelCallId by remember { mutableStateOf<String?>(null) }
    var cancelReason by remember { mutableStateOf("") }
    var cancelReasonError by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val startShiftPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
        if (fineGranted || coarseGranted) {
            viewModel.startShiftWithLocationCheck(
                context = context,
                onSuccess = { Toast.makeText(context, "Vardiya başlatıldı", Toast.LENGTH_SHORT).show() },
                onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
            )
        } else {
            Toast.makeText(context, "Vardiya başlatmak için konum izni gerekli", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.ensureShiftListener()
    }

    DisposableEffect(userBranchId) {
        if (userBranchId.isNotEmpty()) {
            viewModel.startCallsListener(userBranchId)
        }
        onDispose {
            viewModel.stopCallsListener()
        }
    }

    // Timer to update elapsed seconds and expire handled calls after HANDLED_VISIBLE_SECONDS
    var currentTime by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            currentTime = System.currentTimeMillis()
        }
    }

    // İşlenmiş/iptal çağrılar HANDLED_VISIBLE_SECONDS sonra veya müdür temizleyince kaybolur.
    val handledSeenAt by viewModel.handledSeenAt.collectAsStateWithLifecycle()
    val visibleCalls = remember(calls, currentTime, clearedTs, handledSeenAt) {
        calls.filter { call ->
            if (CallStatus.isHandled(call.durum)) {
                val sinceMs = CallStatus.handledSinceMs(
                    durum = call.durum,
                    onaylandiAtMs = call.onaylandiAt?.toDate()?.time,
                    iptalAtMs = call.iptalAt?.toDate()?.time,
                    seenAtMs = handledSeenAt[call.id],
                    createdAtMs = call.createdAt?.toDate()?.time
                )
                if (clearedTs > 0L && sinceMs <= clearedTs) {
                    false // hidden by manager clear button
                } else {
                    CallStatus.isHandledStillVisible(sinceMs, currentTime)
                }
            } else {
                true // bekliyor calls stay indefinitely until approved or cancelled
            }
        }
    }

    val isWaiter = userRole == "garson"
    val isShiftActive = activeShift != null

    Column(modifier = Modifier.fillMaxSize()) {
        // Clear Button for Manager/Admin at top right
        if (!isWaiter) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Canlı Bildirimler",
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Aktif bekleyen ve son ${CallStatus.HANDLED_VISIBLE_SECONDS}sn onaylanan çağrılar",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Button(
                    onClick = { showClearDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrandGreenHover,
                        contentColor = TextPrimary
                    ),
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("clear_approved_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CleaningServices,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Temizle", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Shift status card for garson role at the VERY TOP
        if (isWaiter) {
            val branchLocEnabled = currentBranch?.locationCheckEnabled ?: true

            if (!isShiftActive) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .testTag("shift_card_closed"),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Location Check status badge
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .background(
                                    if (branchLocEnabled) BrandGreenHover else DarkSurfaceSecondary.copy(alpha = 0.5f),
                                    RoundedCornerShape(8.dp)
                                )
                                .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("location_check_status_badge")
                        ) {
                            Icon(
                                imageVector = if (branchLocEnabled) Icons.Default.GpsFixed else Icons.Default.GpsOff,
                                contentDescription = null,
                                tint = if (branchLocEnabled) StatusGreen else TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (branchLocEnabled) "Konum Doğrulaması Aktif" else "Konum Doğrulaması Kapalı",
                                color = if (branchLocEnabled) TextPrimary else TextSecondary,
                                style = MaterialTheme.typography.bodySmall)
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = {
                                ErrorUtils.safeUiAction(context, "Vardiya başlatılamadı") {
                                    if (!branchLocEnabled) {
                                        // Konum kontrolü kapalı: GPS izni ve API sorgusu yapılmaz
                                        viewModel.startShift(
                                            onSuccess = {
                                                Toast.makeText(context, "Vardiya başlatıldı", Toast.LENGTH_SHORT).show()
                                            },
                                            onError = { msg ->
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        )
                                    } else {
                                        // Konum kontrolü açık: GPS izin ve mesafe kontrolü
                                        if (LocationUtils.hasLocationPermission(context)) {
                                            viewModel.startShiftWithLocationCheck(
                                                context = context,
                                                onSuccess = {
                                                    Toast.makeText(context, "Vardiya başlatıldı", Toast.LENGTH_SHORT).show()
                                                },
                                                onError = { msg ->
                                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                }
                                            )
                                        } else {
                                            startShiftPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                )
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("start_shift_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandGreenHover,
                                contentColor = BrandOffWhite
                            ),
                            border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Vardiyayı Başlat", style = MaterialTheme.typography.titleMedium, color = BrandOffWhite)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Vardiyanı başlatınca çağrılar görünecek",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                val isBreak = activeShift?.molada == true

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("shift_card_open"),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(if (isBreak) StatusAmber else StatusGreen, CircleShape)
                                )
                                if (isBreak) {
                                    val breakDurationText = remember(activeShift?.molaBaslangic, currentTime) {
                                        ShiftDateTimeUtils.formatLiveBreakStatus(activeShift?.molaBaslangic, currentTime)
                                    }
                                    Text(
                                        text = breakDurationText,
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.labelLarge)
                                } else {
                                    val shiftDurationText = remember(activeShift?.baslangic, currentTime) {
                                        ShiftDateTimeUtils.formatLiveShiftStatus(activeShift?.baslangic, currentTime)
                                    }
                                    Text(
                                        text = shiftDurationText,
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.labelLarge)
                                }
                            }

                            if (isBreak) {
                                Surface(
                                    color = StatusAmber.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "MOLA",
                                        color = StatusAmber,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isBreak) {
                                Button(
                                    onClick = {
                                        viewModel.endBreak(
                                            onSuccess = {
                                                Toast.makeText(context, "Moladan dönüldü", Toast.LENGTH_SHORT).show()
                                            },
                                            onError = { msg ->
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = BrandGreenHover,
                                        contentColor = BrandOffWhite
                                    ),
                                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("end_break_button")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Moladan Dön", style = MaterialTheme.typography.labelMedium)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        viewModel.startBreak(
                                            onSuccess = {
                                                Toast.makeText(context, "Molaya çıkıldı", Toast.LENGTH_SHORT).show()
                                            },
                                            onError = { msg ->
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = BrandSecondaryForest,
                                        contentColor = BrandOffWhite
                                    ),
                                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("start_break_button")
                                ) {
                                    Icon(Icons.Default.Pause, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Molaya Çık", style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    viewModel.endShift(
                                        onSuccess = {
                                            Toast.makeText(context, "Vardiya bitirildi", Toast.LENGTH_SHORT).show()
                                        },
                                        onError = { msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    )
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = StatusRed
                                ),
                                border = BorderStroke(1.dp, StatusRed.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("end_shift_button")
                            ) {
                                Text("Vardiyayı Bitir", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        // Call List or Empty State
        if (isWaiter && !isShiftActive) {
            // Hide calls list when shift is closed
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Vardiya Kapalı",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyLarge)
                }
            }
        } else if (visibleCalls.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.NotificationsNone,
                        contentDescription = null,
                        tint = TextSecondary.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Çağrı yok",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyLarge)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(visibleCalls, key = { it.id }) { call ->
                    val isApproved = CallStatus.isProcessed(call.durum)
                    val isCancelled = CallStatus.isCancelled(call.durum)
                    val isPending = !isApproved && !isCancelled

                    val pulseTransition = rememberInfiniteTransition(label = "badgePulse_${call.id}")
                    val pulseAlpha by if (isPending && (call.tip == "garson" || call.tip == "hesap" || call.tip.isEmpty())) {
                        pulseTransition.animateFloat(
                            initialValue = 0.50f,
                            targetValue = 0.95f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "pulseAlpha"
                        )
                    } else {
                        remember { mutableFloatStateOf(0.40f) }
                    }

                    val borderStroke = when {
                        isApproved -> BorderStroke(1.dp, StatusGreen.copy(alpha = 0.4f))
                        isCancelled -> BorderStroke(1.dp, StatusRed.copy(alpha = 0.4f))
                        else -> BorderStroke(1.dp, BorderColor)
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_card_${call.id}"),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        border = borderStroke,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Left: Table No & Elapsed time / Approval status / Cancel status
                                Column(
                                    horizontalAlignment = Alignment.Start,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = FormatUtils.formatMasaTitle(call.masaNo),
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.headlineSmall)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val statusSubtext = when {
                                        isApproved && call.durum != CallStatus.ONAYLANDI -> {
                                            // WordPress panelinden işlenen çağrı: durum etiketi
                                            CallStatus.label(call.durum) +
                                                if (call.onaylayanAd.isNotEmpty()) " — ${call.onaylayanAd}" else ""
                                        }
                                        isApproved -> {
                                            if (call.createdAt != null && call.onaylandiAt != null) {
                                                val sec = (call.onaylandiAt.toDate().time - call.createdAt.toDate().time) / 1000
                                                if (sec >= 0) "$sec. saniyede onaylandı" else "${call.onaylayanAd.ifEmpty { "Personel" }} onayladı"
                                            } else if (call.onaylayanAd.isNotEmpty()) {
                                                "${call.onaylayanAd} onayladı"
                                            } else {
                                                "Onaylandı"
                                            }
                                        }
                                        isCancelled -> {
                                            val iptalEden = call.iptalEdenAd.ifEmpty { "Personel" }
                                            "İptal edildi — $iptalEden"
                                        }
                                        else -> formatPendingCallTime(call.createdAt, currentTime)
                                    }

                                    Text(
                                        text = statusSubtext,
                                        color = when {
                                            isApproved -> StatusGreen
                                            isCancelled -> StatusRed
                                            else -> TextSecondary
                                        },
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    if (isCancelled && call.iptalNedeni.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Neden: ${call.iptalNedeni}",
                                            color = StatusRed,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Center: Call type Label (sakin yüzey + görünür muted/amber metin, altın border yok)
                                val badgeTextColor = when (call.tip) {
                                    "siparis" -> StatusGreen
                                    "hesap" -> StatusAmber
                                    else -> BrandOffWhite
                                }
                                val badgeLabel = when (call.tip) {
                                    "siparis" -> "Sipariş"
                                    "hesap" -> "Hesap İstiyor"
                                    else -> "Garson Çağırıyor"
                                }

                                Surface(
                                    color = BrandSecondaryForest,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, BorderColor)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    ) {
                                        if (isPending) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .background(
                                                        color = (if (call.tip == "hesap") StatusAmber else BrandGoldLight).copy(alpha = pulseAlpha),
                                                        shape = CircleShape
                                                    )
                                            )
                                        }
                                        Text(
                                            text = badgeLabel,
                                            color = badgeTextColor,
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                // Right: Actions or Status
                                if (isApproved) {
                                    val onaylayan = call.onaylayanAd.ifEmpty { "Personel" }
                                    Text(
                                        text = if (call.durum == CallStatus.ONAYLANDI) "✓ $onaylayan onayladı"
                                            else "✓ ${CallStatus.label(call.durum)}",
                                        color = StatusGreen,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.testTag("approved_text_${call.id}")
                                    )
                                } else if (isCancelled) {
                                    Text(
                                        text = "✕ İptal",
                                        color = StatusRed,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.testTag("cancelled_text_${call.id}")
                                    )
                                } else {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (call.tip == "siparis") {
                                            OutlinedButton(
                                                onClick = {
                                                    cancelCallId = call.id
                                                    cancelReason = ""
                                                    cancelReasonError = false
                                                },
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    contentColor = StatusRed
                                                ),
                                                border = BorderStroke(1.dp, StatusRed.copy(alpha = 0.45f)),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("cancel_button_${call.id}")
                                            ) {
                                                Text("İptal", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }

                                        Button(
                                            onClick = {
                                                viewModel.approveCall(
                                                    callId = call.id,
                                                    onError = { errorMsg ->
                                                        Toast.makeText(context, "Onay hatası: $errorMsg", Toast.LENGTH_LONG).show()
                                                    }
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = BrandGreenHover,
                                                contentColor = BrandOffWhite
                                            ),
                                            border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("approve_button_${call.id}")
                                        ) {
                                            Text("Onayla", style = MaterialTheme.typography.labelMedium, color = BrandOffWhite)
                                        }
                                    }
                                }
                            }

                            // Body for Sipariş products list
                            if (call.tip == "siparis" && call.items.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                HorizontalDivider(color = BorderColor, thickness = 1.dp)
                                Spacer(modifier = Modifier.height(10.dp))

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = "(çevrilemedi)",
                                                            color = StatusAmber,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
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

    if (cancelCallId != null) {
        val targetCallId = cancelCallId!!
        AlertDialog(
            onDismissRequest = {
                cancelCallId = null
                cancelReason = ""
                cancelReasonError = false
            },
            containerColor = DarkSurface,
            title = {
                Text(
                    text = "Siparişi İptal Et",
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column {
                    Text(
                        text = "Lütfen siparişin iptal edilme nedenini giriniz:",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = cancelReason,
                        onValueChange = {
                            cancelReason = it
                            if (it.trim().isNotEmpty()) cancelReasonError = false
                        },
                        label = { Text("İptal nedeni") },
                        isError = cancelReasonError,
                        singleLine = false,
                        maxLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealPrimary,
                            unfocusedBorderColor = TextSecondary,
                            focusedLabelColor = TealPrimary,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            errorBorderColor = StatusRed,
                            errorLabelColor = StatusRed
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cancel_reason_input")
                    )
                    if (cancelReasonError) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Lütfen iptal nedenini giriniz.",
                            color = StatusRed,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        ErrorUtils.safeUiAction(context, "Sipariş iptal edilemedi") {
                            val trimmed = cancelReason.trim()
                            if (trimmed.isEmpty()) {
                                cancelReasonError = true
                                Toast.makeText(context, "Lütfen iptal nedenini giriniz", Toast.LENGTH_SHORT).show()
                            } else {
                                viewModel.cancelCall(
                                    callId = targetCallId,
                                    reason = trimmed,
                                    onSuccess = {
                                        Toast.makeText(context, "Sipariş iptal edildi", Toast.LENGTH_SHORT).show()
                                    }
                                )
                                cancelCallId = null
                                cancelReason = ""
                                cancelReasonError = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusRed,
                        contentColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("confirm_cancel_button")
                ) {
                    Text("İptal Et", style = MaterialTheme.typography.titleMedium)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        ErrorUtils.safeUiAction(context) {
                            cancelCallId = null
                            cancelReason = ""
                            cancelReasonError = false
                        }
                    },
                    modifier = Modifier.testTag("dismiss_cancel_button")
                ) {
                    Text("Vazgeç", color = TextSecondary)
                }
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = DarkSurface,
            title = { Text("Bildirimleri Temizle", color = TextPrimary, style = MaterialTheme.typography.titleMedium) },
            text = { Text("Onaylanmış bildirimler temizlensin mi?", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        ErrorUtils.safeUiAction(context, "Bildirimler temizlenemedi") {
                            viewModel.clearApprovedNotifications()
                            showClearDialog = false
                            Toast.makeText(context, "Onaylanmış bildirimler temizlendi.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f))
                ) {
                    Text("Temizle", style = MaterialTheme.typography.titleMedium)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Vazgeç", color = TextSecondary)
                }
            }
        )
    }
}
