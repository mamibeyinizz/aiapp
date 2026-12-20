package com.example.ui

import com.example.utils.CallStatus
import com.example.utils.FormatUtils
import com.example.utils.LiveCallItem
import com.example.utils.LiveCalls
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
fun NotificationsTab(viewModel: AppViewModel, onOpenShiftTab: () -> Unit = {}) {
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

    // Çağrı listesi göründüğünde (sekme açıldı / uygulama öne geldi) çalan çağrı sesi durur.
    val soundOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(soundOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) com.example.utils.SoundSettingsManager.stopCallSound()
        }
        soundOwner.lifecycle.addObserver(obs)
        onDispose { soundOwner.lifecycle.removeObserver(obs) }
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
    // Ekran başına TEK zamanlayıcı. Değer yalnızca rozet/vardiya etiketi gibi küçük yaprak composable'larda okunur;
    // liste süzgeci derivedStateOf ile hesaplanır (görünür küme değişmedikçe yeniden çizim yok).
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now.longValue = System.currentTimeMillis()
        }
    }

    // İşlenmiş/iptal çağrılar HANDLED_VISIBLE_SECONDS sonra veya müdür temizleyince kaybolur.
    val handledSeenAt by viewModel.handledSeenAt.collectAsStateWithLifecycle()
    val visibleCalls by remember(calls, clearedTs, handledSeenAt) { derivedStateOf {
        val currentTime = now.longValue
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
    } }

    // En uzun bekleyen üstte; işlenmişler bekleyenlerin altında (saf fonksiyon: LiveCalls.orderLiveCalls).
    val orderedCalls = remember(visibleCalls) { LiveCalls.orderLiveCalls(visibleCalls) }
    // Aynı masanın birden fazla bekleyen çağrısı tek grup kartında (onay yine çağrı bazında).
    val liveItems = remember(orderedCalls) { LiveCalls.groupLiveCalls(orderedCalls) }

    val isWaiter = userRole == "garson"
    val isShiftActive = activeShift != null

    Column(modifier = Modifier.fillMaxSize()) {
        // Müdür/Admin: onaylananları gizle düğmesi (sağ üst)
        if (!isWaiter) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Başlık yok: üst çubuk zaten "Çağrılar" yazıyor (tekrar etmesin); yalnız açıklama + gizle düğmesi.
                Text(
                    text = "Bekleyen ve son ${CallStatus.HANDLED_VISIBLE_SECONDS} saniyede onaylanan çağrılar",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                )
                // Davranış değişmedi: yalnızca bu cihazda, o ana kadar onaylanan/iptal edilen çağrıları canlı listeden gizler.
                Button(
                    onClick = { showClearDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrandGreenHover,
                        contentColor = TextPrimary
                    ),
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("clear_approved_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.VisibilityOff,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Onaylananları gizle", style = MaterialTheme.typography.labelMedium)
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
                                style = MaterialTheme.typography.labelMedium)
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
                // Uzun vardiya: derivedStateOf → saniyelik zamanlayıcı yalnızca eşik geçilince üst composable'ı yeniden çizer.
                val shiftSeverity by remember(activeShift?.baslangic, isBreak) {
                    derivedStateOf {
                        if (isBreak) ShiftDateTimeUtils.ShiftSeverity.NORMAL
                        else ShiftDateTimeUtils.shiftSeverity(activeShift?.baslangic, now.longValue)
                    }
                }
                val severityColor = when (shiftSeverity) {
                    ShiftDateTimeUtils.ShiftSeverity.VERY_LONG -> StatusRedText
                    ShiftDateTimeUtils.ShiftSeverity.LONG -> StatusAmber
                    ShiftDateTimeUtils.ShiftSeverity.NORMAL -> null
                }

                // Tek satır: yüksek eylem butonları (Molaya Çık/Moladan Dön/Vardiyayı Bitir) yalnızca Vardiyam sekmesinde.
                OpenShiftCard(
                    startedAt = if (isBreak) activeShift?.molaBaslangic else activeShift?.baslangic,
                    isBreak = isBreak,
                    now = now,
                    severityColor = severityColor,
                    onOpen = onOpenShiftTab
                )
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
                        style = MaterialTheme.typography.titleMedium)
                }
            }
        } else if (visibleCalls.isEmpty()) {
            EmptyStateMessage(
                icon = Icons.Default.NotificationsNone,
                title = "Bekleyen çağrı yok",
                description = "Masalardan gelen garson, hesap ve sipariş çağrıları anında burada belirir.",
                modifier = Modifier.fillMaxWidth().weight(1f).testTag("calls_empty_state")
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(liveItems, key = { it.key }) { item ->
                    // Çift dokunma koruması: aynı çağrı için onay isteği sürerken ikinci dokunuş yok sayılır.
                    val approving = remember(item.key) { HashSet<String>() }
                    val onApprove: (Call) -> Unit = { c ->
                        if (approving.add(c.id)) {
                            viewModel.approveCall(
                                callId = c.id,
                                onError = { errorMsg ->
                                    approving.remove(c.id)
                                    Toast.makeText(context, "Çağrı onaylanamadı: $errorMsg", Toast.LENGTH_LONG).show()
                                }
                            )
                        }
                    }
                    val onCancel: (Call) -> Unit = { c ->
                        cancelCallId = c.id
                        cancelReason = ""
                        cancelReasonError = false
                    }
                    when (item) {
                        is LiveCallItem.Single -> LiveCallCard(item.call, now, onApprove, onCancel)
                        is LiveCallItem.Group -> LiveCallGroupCard(item.masaNo, item.calls, now, onApprove, onCancel)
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
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.screenHeading()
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
                            color = StatusRedText,
                            style = MaterialTheme.typography.bodyMedium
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
            title = { Text("Onaylananları gizle", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
            text = {
                Text(
                    "Onaylanan ve iptal edilen çağrılar bu listeden gizlensin mi? Çağrı Geçmişi'nde görünmeye devam eder.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        ErrorUtils.safeUiAction(context, "Çağrılar gizlenemedi") {
                            viewModel.clearApprovedNotifications()
                            showClearDialog = false
                            Toast.makeText(context, "Onaylanan çağrılar gizlendi.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = dialogPrimaryButtonColors(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_clear_approved_button")
                ) {
                    Text("Gizle", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Vazgeç", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
                }
            }
        )
    }
}

/** Vardiya kartı etiketi: saniyelik zamanı yalnızca burada okur (üst composable yeniden çizilmez). */
/**
 * Açık vardiya kartının TalkBack açıklaması: durum METİN olarak söylenir (yeşil/amber nokta tek başına bilgi taşımaz),
 * uzun vardiya uyarısı varsa eklenir, son olarak eylem.
 */
internal fun shiftCardDescription(statusText: String, longWarning: String?): String =
    listOfNotNull(statusText.replace(" · ", ", "), longWarning, "Vardiyam sekmesini aç").joinToString(". ")

/** Garson Çağrılar sekmesindeki açık vardiya/mola kartı (durumsuz; birim testinde doğrudan çizilir). */
@Composable
internal fun OpenShiftCard(
    startedAt: com.google.firebase.Timestamp?,
    isBreak: Boolean,
    now: androidx.compose.runtime.LongState,
    severityColor: Color?,
    onOpen: () -> Unit,
) {
    val label = ShiftDateTimeUtils.shiftCardLabel(startedAt, isBreak, now.longValue)
    Card(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            // Tek odak: "Vardiya açık, 3 sa 12 dk. Vardiyam sekmesini aç" (renk noktası dekoratif).
            .semantics { contentDescription = shiftCardDescription(label.text, if (severityColor != null) ShiftDateTimeUtils.LONG_SHIFT_MESSAGE else null) }
            .testTag("shift_card_open"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(if (severityColor != null) 2.dp else 1.dp, severityColor ?: BorderColor),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(if (isBreak) StatusAmber else StatusGreen, CircleShape)
            )
            ShiftCardLabel(
                startedAt = startedAt,
                isBreak = isBreak,
                now = now,
                severityColor = severityColor,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = TextSecondary
            )
        }
    }
}

@Composable
private fun ShiftCardLabel(
    startedAt: com.google.firebase.Timestamp?,
    isBreak: Boolean,
    now: androidx.compose.runtime.LongState,
    severityColor: Color?,
    modifier: Modifier = Modifier,
) {
    val cardLabel = ShiftDateTimeUtils.shiftCardLabel(startedAt, isBreak, now.longValue)
    Column(modifier = modifier) {
        Text(
            text = cardLabel.text,
            color = severityColor ?: if (cardLabel.warning) StatusAmber else TextPrimary,
            style = MaterialTheme.typography.labelLarge,
        )
        if (severityColor != null) {
            Text(
                text = ShiftDateTimeUtils.LONG_SHIFT_MESSAGE,
                color = severityColor,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("shift_strip_long_warning")
            )
        }
    }
}
