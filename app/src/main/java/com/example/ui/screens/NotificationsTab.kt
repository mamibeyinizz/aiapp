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

    // Timer to update elapsed seconds and expire approved calls after 120s
    var currentTime by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            currentTime = System.currentTimeMillis()
        }
    }

    // Filter calls: approved or cancelled calls disappear 120 seconds after action OR if cleared by manager
    val visibleCalls = remember(calls, currentTime, clearedTs) {
        calls.filter { call ->
            if (call.durum == "onaylandi") {
                val onayAtMs = call.onaylandiAt?.toDate()?.time ?: call.createdAt?.toDate()?.time ?: 0L
                if (clearedTs > 0L && onayAtMs <= clearedTs) {
                    false // hidden by manager clear button
                } else {
                    val diffSec = (currentTime - onayAtMs) / 1000
                    diffSec <= 120
                }
            } else if (call.durum == "iptal") {
                val iptalAtMs = call.iptalAt?.toDate()?.time ?: call.createdAt?.toDate()?.time ?: 0L
                if (clearedTs > 0L && iptalAtMs <= clearedTs) {
                    false // hidden by manager clear button
                } else {
                    val diffSec = (currentTime - iptalAtMs) / 1000
                    diffSec <= 120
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
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = "Aktif bekleyen ve son 120sn onaylanan çağrılar",
                        color = TextSecondary,
                        fontSize = 11.sp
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
                    Text("Temizle", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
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
                            Text("Vardiyayı Başlat", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = BrandOffWhite)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Vardiyanı başlatınca çağrılar görünecek",
                            color = TextSecondary,
                            fontSize = 14.sp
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
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    val shiftDurationText = remember(activeShift?.baslangic, currentTime) {
                                        ShiftDateTimeUtils.formatLiveShiftStatus(activeShift?.baslangic, currentTime)
                                    }
                                    Text(
                                        text = shiftDurationText,
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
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
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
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
                                        .height(40.dp)
                                        .testTag("end_break_button")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Moladan Dön", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                                        .height(40.dp)
                                        .testTag("start_break_button")
                                ) {
                                    Icon(Icons.Default.Pause, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Molaya Çık", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                                    .height(40.dp)
                                    .testTag("end_shift_button")
                            ) {
                                Text("Vardiyayı Bitir", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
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
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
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
                    val isApproved = call.durum == "onaylandi"
                    val isCancelled = call.durum == "iptal"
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
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val statusSubtext = when {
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
                                        fontSize = 12.sp,
                                        fontWeight = if (isCancelled) FontWeight.SemiBold else FontWeight.Normal
                                    )

                                    if (isCancelled && call.iptalNedeni.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Neden: ${call.iptalNedeni}",
                                            color = StatusRed,
                                            fontSize = 11.sp,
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
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                // Right: Actions or Status
                                if (isApproved) {
                                    val onaylayan = call.onaylayanAd.ifEmpty { "Personel" }
                                    Text(
                                        text = "✓ $onaylayan onayladı",
                                        color = StatusGreen,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.testTag("approved_text_${call.id}")
                                    )
                                } else if (isCancelled) {
                                    Text(
                                        text = "✕ İptal",
                                        color = StatusRed,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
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
                                                    .height(40.dp)
                                                    .testTag("cancel_button_${call.id}")
                                            ) {
                                                Text("İptal", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                                                .height(42.dp)
                                                .testTag("approve_button_${call.id}")
                                        ) {
                                            Text("Onayla", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BrandOffWhite)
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
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 14.sp
                                            )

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
                                                        fontSize = 12.sp,
                                                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                                    )
                                                    if (hasError) {
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = "(çevrilemedi)",
                                                            color = StatusAmber,
                                                            fontSize = 11.sp,
                                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                                            fontWeight = FontWeight.SemiBold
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
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "Lütfen siparişin iptal edilme nedenini giriniz:",
                        color = TextSecondary,
                        fontSize = 13.sp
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
                            fontSize = 11.sp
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
                    Text("İptal Et", fontWeight = FontWeight.Bold)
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
            title = { Text("Bildirimleri Temizle", color = TextPrimary, fontWeight = FontWeight.Bold) },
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
                    Text("Temizle", fontWeight = FontWeight.Bold)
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
