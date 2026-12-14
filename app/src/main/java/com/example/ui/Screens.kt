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

// --- UTILS ---

fun formatPendingCallTime(createdAt: Timestamp?, nowMs: Long): String {
    if (createdAt == null) return "az önce çağrıldı"
    val diffMs = nowMs - createdAt.toDate().time
    val diffSec = diffMs / 1000
    if (diffSec < 60) {
        return if (diffSec <= 0) "az önce çağrıldı" else "$diffSec sn önce çağrıldı"
    }
    val diffMin = diffSec / 60
    if (diffMin < 60) return "$diffMin dk önce çağrıldı"
    val diffHrs = diffMin / 60
    if (diffHrs < 24) return "$diffHrs saat önce çağrıldı"
    return "${diffHrs / 24} gün önce çağrıldı"
}

// --- SHARED COMPONENTS ---
@Composable
fun LiveApprovalBanner(info: ApprovedCallInfo?, onDismiss: () -> Unit) {
    AnimatedVisibility(
        visible = info != null,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -it })
    ) {
        if (info != null) {
            LaunchedEffect(info.timestamp) {
                delay(3000)
                onDismiss()
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .testTag("live_approval_banner"),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.4f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = StatusGreen,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${FormatUtils.formatMasaTitle(info.masaNo)} Onaylandı",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "${info.onaylayanAd} tarafından onaylandı.",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExitConfirmDialog(
    onDismiss: () -> Unit,
    onConfirmExit: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Text(
                text = "Çıkış",
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "Uygulamadan çıkmak istediğinize emin misiniz?",
                color = TextSecondary,
                fontSize = 14.sp
            )
        },
        confirmButton = {
            OutlinedButton(
                onClick = {
                    ErrorUtils.safeUiAction(context) {
                        onConfirmExit()
                    }
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = StatusRed
                ),
                border = BorderStroke(1.dp, StatusRed.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("confirm_exit_app_button")
            ) {
                Text("Çık", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    ErrorUtils.safeUiAction(context) {
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("cancel_exit_app_button")
            ) {
                Text("İptal", color = TextSecondary)
            }
        }
    )
}

/**
 * Fully adaptive, responsive tab bar for branch management screens.
 * Perfectly balances all 4 tabs across all screen widths (320dp, 360dp, 390dp, 1366dp),
 * eliminates tab truncation and right-edge clipping, supports smooth auto-scrolling
 * to center active tabs on narrow viewports, and keeps the gold active indicator aligned.
 */
@Composable
fun AdaptiveBranchTabRow(
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = remember {
        listOf(
            Triple("Kullanıcılar", Icons.Default.Group, 0),
            Triple("Personel", Icons.Default.Badge, 1),
            Triple("Duyurular", Icons.Default.Campaign, 2),
            Triple("Şube", Icons.Default.Store, 3)
        )
    }

    val scrollState = rememberScrollState()
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(DarkSurface)
    ) {
        val totalWidth = maxWidth
        val isWideScreen = totalWidth >= 640.dp

        // Tab width calculation:
        // On wide screens (>=640dp up to 1366dp): max 640dp row, centered on screen, tabs are 160dp each.
        // On standard mobile screens (300dp - 639dp): all 4 tabs share 100% of the screen width equally (totalWidth / 4).
        // Zero right-edge cut-off, zero half-visible tabs, clean 4-tab fit across 320dp, 360dp, 390dp.
        // On extreme narrow screens (<300dp): tabs have min 75dp width with smooth auto-scroll to active tab.
        val minTabWidth = 75.dp
        val needsScroll = totalWidth < (minTabWidth * tabs.size)

        val tabWidth = when {
            isWideScreen -> 160.dp
            needsScroll -> minTabWidth
            else -> totalWidth / tabs.size
        }

        val contentWidth = if (isWideScreen || needsScroll) (tabWidth * tabs.size) else totalWidth

        // Smoothly auto-align active tab into visible viewport when selected on scrollable screens
        LaunchedEffect(selectedTabIndex, needsScroll) {
            if (needsScroll) {
                val tabWidthPx = with(density) { tabWidth.toPx() }
                val containerWidthPx = with(density) { totalWidth.toPx() }
                val targetScroll = (selectedTabIndex * tabWidthPx) - (containerWidthPx / 2) + (tabWidthPx / 2)
                scrollState.animateScrollTo(targetScroll.toInt().coerceAtLeast(0))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (needsScroll) Modifier.horizontalScroll(scrollState) else Modifier),
            contentAlignment = if (isWideScreen) Alignment.Center else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .width(contentWidth)
                    .height(54.dp)
            ) {
                // Tab Items
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { (title, icon, index) ->
                        val isSelected = selectedTabIndex == index

                        Box(
                            modifier = Modifier
                                .width(tabWidth)
                                .fillMaxHeight()
                                .clickable { onTabSelected(index) }
                                .padding(horizontal = 2.dp)
                                .testTag("branch_tab_$index"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = title,
                                    modifier = Modifier.size(if (totalWidth < 340.dp) 17.dp else 19.dp),
                                    tint = if (isSelected) BrandGoldLight else TextSecondary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = title,
                                    fontSize = when {
                                        totalWidth < 340.dp -> 10.sp
                                        totalWidth < 380.dp -> 11.sp
                                        else -> 12.sp
                                    },
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) BrandOffWhite else TextSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                // Active Gold Indicator
                val animatedLeft by animateDpAsState(
                    targetValue = tabWidth * selectedTabIndex,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    label = "tab_indicator_left"
                )

                // Gold Line positioned cleanly under the active tab
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = animatedLeft)
                        .width(tabWidth)
                        .height(3.dp)
                        .padding(horizontal = if (isWideScreen) 16.dp else 6.dp)
                        .background(
                            color = BrandGold,
                            shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
                        )
                )
            }
        }

        // Bottom subtle border divider
        HorizontalDivider(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            color = BorderColor.copy(alpha = 0.35f),
            thickness = 0.5.dp
        )
    }
}

@Composable
fun ProfileMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    badge: String? = null,
    badgeColor: Color = BrandGold,
    titleColor: Color = TextPrimary,
    iconTint: Color = TextSecondary,
    onClick: () -> Unit,
    testTag: String = ""
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(if (titleColor == StatusRed) StatusRed.copy(alpha = 0.12f) else BrandGreenHover, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = titleColor, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(text = subtitle, color = TextSecondary, fontSize = 12.sp)
        }

        if (badge != null) {
            Surface(
                color = badgeColor.copy(alpha = 0.2f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.5f))
            ) {
                Text(
                    text = badge,
                    color = badgeColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun CustomDateRangePickerDialog(
    initialStartCal: java.util.Calendar,
    initialEndCal: java.util.Calendar,
    onDismiss: () -> Unit,
    onConfirm: (java.util.Calendar, java.util.Calendar) -> Unit
) {
    val context = LocalContext.current
    var tempStartCal by remember {
        mutableStateOf(java.util.Calendar.getInstance().apply {
            timeInMillis = initialStartCal.timeInMillis
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        })
    }
    var tempEndCal by remember {
        mutableStateOf(java.util.Calendar.getInstance().apply {
            timeInMillis = initialEndCal.timeInMillis
            set(java.util.Calendar.HOUR_OF_DAY, 23)
            set(java.util.Calendar.MINUTE, 59)
            set(java.util.Calendar.SECOND, 59)
            set(java.util.Calendar.MILLISECOND, 999)
        })
    }

    val dateFormatter = remember { java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.forLanguageTag("tr")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Text(
                text = "Tarih Aralığı Seçin",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Başlangıç Tarihi
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceSecondary),
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Başlangıç Tarihi", color = TextSecondary, fontSize = 12.sp)
                            Text(
                                text = dateFormatter.format(tempStartCal.time),
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                        Button(
                            onClick = {
                                ErrorUtils.safeUiAction(context, "Tarih seçici açılamadı") {
                                    android.app.DatePickerDialog(
                                        context,
                                        { _, year, month, dayOfMonth ->
                                            val newCal = java.util.Calendar.getInstance().apply {
                                                set(year, month, dayOfMonth, 0, 0, 0)
                                                set(java.util.Calendar.MILLISECOND, 0)
                                            }
                                            tempStartCal = newCal
                                        },
                                        tempStartCal.get(java.util.Calendar.YEAR),
                                        tempStartCal.get(java.util.Calendar.MONTH),
                                        tempStartCal.get(java.util.Calendar.DAY_OF_MONTH)
                                    ).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandGreenHover,
                                contentColor = BrandOffWhite
                            ),
                            border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Seç", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Bitiş Tarihi
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceSecondary),
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Bitiş Tarihi", color = TextSecondary, fontSize = 12.sp)
                            Text(
                                text = dateFormatter.format(tempEndCal.time),
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                        Button(
                            onClick = {
                                ErrorUtils.safeUiAction(context, "Tarih seçici açılamadı") {
                                    android.app.DatePickerDialog(
                                        context,
                                        { _, year, month, dayOfMonth ->
                                            val newCal = java.util.Calendar.getInstance().apply {
                                                set(year, month, dayOfMonth, 23, 59, 59)
                                                set(java.util.Calendar.MILLISECOND, 999)
                                            }
                                            tempEndCal = newCal
                                        },
                                        tempEndCal.get(java.util.Calendar.YEAR),
                                        tempEndCal.get(java.util.Calendar.MONTH),
                                        tempEndCal.get(java.util.Calendar.DAY_OF_MONTH)
                                    ).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandGreenHover,
                                contentColor = BrandOffWhite
                            ),
                            border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Seç", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    ErrorUtils.safeUiAction(context) {
                        val finalStart = (if (tempStartCal.after(tempEndCal)) tempEndCal.clone() else tempStartCal.clone()) as java.util.Calendar
                        val finalEnd = (if (tempStartCal.after(tempEndCal)) tempStartCal.clone() else tempEndCal.clone()) as java.util.Calendar
                        finalStart.set(java.util.Calendar.HOUR_OF_DAY, 0)
                        finalStart.set(java.util.Calendar.MINUTE, 0)
                        finalStart.set(java.util.Calendar.SECOND, 0)
                        finalStart.set(java.util.Calendar.MILLISECOND, 0)

                        finalEnd.set(java.util.Calendar.HOUR_OF_DAY, 23)
                        finalEnd.set(java.util.Calendar.MINUTE, 59)
                        finalEnd.set(java.util.Calendar.SECOND, 59)
                        finalEnd.set(java.util.Calendar.MILLISECOND, 999)

                        onConfirm(finalStart, finalEnd)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandGreenHover,
                    contentColor = BrandOffWhite
                ),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Uygula", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = {
                ErrorUtils.safeUiAction(context) {
                    onDismiss()
                }
            }) {
                Text("İptal", color = TextSecondary)
            }
        }
    )
}

@Composable
fun FilterTabButton(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Button(
        onClick = {
            ErrorUtils.safeUiAction(context) {
                onClick()
            }
        },
        modifier = modifier.testTag(testTag),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isSelected) BrandGreenHover else DarkSurface,
            contentColor = if (isSelected) BrandOffWhite else TextSecondary
        ),
        border = BorderStroke(1.dp, if (isSelected) BrandGold.copy(alpha = 0.5f) else BorderColor),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
    ) {
        Text(
            text = title,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// --- 5.6 ANALYTICS TAB ---
@Composable
fun AnalyticsTab(
    viewModel: AppViewModel,
    siteUrl: String = WORDPRESS_BASE_URL
) {
    val context = LocalContext.current
    var activeFilter by remember { mutableStateOf(StaffDateFilter.TODAY) }
    var showCustomDatePickerDialog by remember { mutableStateOf(false) }

    val calls by viewModel.calls.collectAsStateWithLifecycle()
    val userBranchId by viewModel.userBranchId.collectAsStateWithLifecycle()

    LaunchedEffect(userBranchId) {
        if (userBranchId.isNotEmpty()) {
            viewModel.startCallsListener(userBranchId)
        }
    }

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

    val (baslangicStr, bitisStr) = remember(activeFilter, customStartCal, customEndCal) {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val todayCal = java.util.Calendar.getInstance()
        val todayStr = sdf.format(todayCal.time)

        when (activeFilter) {
            StaffDateFilter.TODAY -> {
                Pair(todayStr, todayStr)
            }
            StaffDateFilter.WEEK -> {
                val cal = java.util.Calendar.getInstance()
                cal.firstDayOfWeek = java.util.Calendar.MONDAY
                cal.set(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.MONDAY)
                if (cal.after(todayCal)) {
                    cal.add(java.util.Calendar.DAY_OF_MONTH, -7)
                }
                Pair(sdf.format(cal.time), todayStr)
            }
            StaffDateFilter.MONTH -> {
                val cal = java.util.Calendar.getInstance()
                cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
                Pair(sdf.format(cal.time), todayStr)
            }
            StaffDateFilter.CUSTOM -> {
                Pair(sdf.format(customStartCal.time), sdf.format(customEndCal.time))
            }
        }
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

    val tableSiparisCalls = remember(calls, rangeStartMs, rangeEndMs, userBranchId) {
        calls.filter { call ->
            (userBranchId.isEmpty() || call.branchId == userBranchId) &&
            call.tip == "siparis" && run {
                val ts = call.createdAt?.toDate()?.time ?: 0L
                ts in rangeStartMs..rangeEndMs
            }
        }
    }

    val groupedTableOrders = remember(tableSiparisCalls) {
        tableSiparisCalls.groupBy { it.masaNo }
            .mapValues { entry -> entry.value.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
            .toList()
            .sortedBy { (masaNo, _) -> masaNo.toIntOrNull() ?: Int.MAX_VALUE }
    }

    var analyticsData by remember { mutableStateOf<AnalyticsResponse?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun loadAnalytics() {
        isLoading = true
        errorMessage = null
        viewModel.fetchAnalytics(
            baslangic = baslangicStr,
            bitis = bitisStr,
            siteUrl = siteUrl
        ) { data, err ->
            isLoading = false
            if (err != null) {
                errorMessage = err
            } else {
                analyticsData = data
            }
        }
    }

    LaunchedEffect(baslangicStr, bitisStr, siteUrl) {
        loadAnalytics()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // Top Header with Refresh Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Analiz Özeti",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            IconButton(
                onClick = {
                    ErrorUtils.safeUiAction(context, "Analiz yenilenemedi") {
                        loadAnalytics()
                    }
                },
                enabled = !isLoading,
                modifier = Modifier.testTag("refresh_analytics_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = BrandGold,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Yenile",
                        tint = BrandOffWhite
                    )
                }
            }
        }

        // Filter Tabs (Bugün, Bu Hafta, Bu Ay, Tarih Seç)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterTabButton(
                title = "Bugün",
                isSelected = activeFilter == StaffDateFilter.TODAY,
                onClick = { activeFilter = StaffDateFilter.TODAY },
                testTag = "analytics_filter_today",
                modifier = Modifier.widthIn(min = 72.dp)
            )
            FilterTabButton(
                title = "Bu Hafta",
                isSelected = activeFilter == StaffDateFilter.WEEK,
                onClick = { activeFilter = StaffDateFilter.WEEK },
                testTag = "analytics_filter_week",
                modifier = Modifier.widthIn(min = 84.dp)
            )
            FilterTabButton(
                title = "Bu Ay",
                isSelected = activeFilter == StaffDateFilter.MONTH,
                onClick = { activeFilter = StaffDateFilter.MONTH },
                testTag = "analytics_filter_month",
                modifier = Modifier.widthIn(min = 76.dp)
            )
            FilterTabButton(
                title = if (activeFilter == StaffDateFilter.CUSTOM) customRangeStr else "Tarih Seç",
                isSelected = activeFilter == StaffDateFilter.CUSTOM,
                onClick = {
                    ErrorUtils.safeUiAction(context) {
                        showCustomDatePickerDialog = true
                    }
                },
                testTag = "analytics_filter_custom",
                modifier = Modifier.widthIn(min = 90.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = BrandGold)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Analiz verileri yükleniyor...", color = TextSecondary, fontSize = 14.sp)
                }
            }
        } else if (errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = BrandGoldLight.copy(alpha = 0.85f),
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = errorMessage ?: "Sunucu yanıt vermedi, lütfen tekrar deneyin.",
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            ErrorUtils.safeUiAction(context) {
                                loadAnalytics()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrandGreenHover,
                            contentColor = BrandOffWhite
                        ),
                        border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Tekrar Dene", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            val data = analyticsData
            val hasData = data != null && (
                data.toplamGoruntulenme > 0 ||
                data.tekilZiyaretci > 0 ||
                data.toplamTiklama > 0 ||
                data.enCok.isNotEmpty() ||
                data.enAz.isNotEmpty() ||
                data.masalar.isNotEmpty()
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                // Masa Bazlı Siparişler
                if (groupedTableOrders.isNotEmpty()) {
                    item {
                        AnalyticsTableOrdersSection(groupedOrders = groupedTableOrders)
                    }
                }

                if (!hasData && groupedTableOrders.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Outlined.BarChart,
                                    contentDescription = null,
                                    tint = BrandTextMuted.copy(alpha = 0.5f),
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Henüz Veri Yok",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Seçilen tarih aralığında sipariş veya menü görüntüleme kaydı bulunmuyor.",
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 24.dp)
                                )
                            }
                        }
                    }
                }

                if (hasData) {
                    // Top 3 Summary Cards
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AnalyticsSummaryCard(
                                title = "Görüntülenme",
                                value = data!!.toplamGoruntulenme.toString(),
                                icon = Icons.Default.Visibility,
                                modifier = Modifier.weight(1f)
                            )
                            AnalyticsSummaryCard(
                                title = "Tekil Ziyaretçi",
                                value = data.tekilZiyaretci.toString(),
                                icon = Icons.Default.Person,
                                modifier = Modifier.weight(1f)
                            )
                            AnalyticsSummaryCard(
                                title = "Ürün Tıklaması",
                                value = data.toplamTiklama.toString(),
                                icon = Icons.Default.TouchApp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // En Çok İlgi Gören Ürünler
                    if (data!!.enCok.isNotEmpty()) {
                        item {
                            AnalyticsProductListSection(
                                title = "En Çok İlgi Gören Ürünler",
                                icon = Icons.AutoMirrored.Filled.TrendingUp,
                                items = data.enCok.take(10)
                            )
                        }
                    }

                    // En Az İlgi Gören Ürünler
                    if (data.enAz.isNotEmpty()) {
                        item {
                            AnalyticsProductListSection(
                                title = "En Az İlgi Gören Ürünler",
                                icon = Icons.AutoMirrored.Filled.TrendingDown,
                                items = data.enAz.take(10)
                            )
                        }
                    }

                    // Masa Bazlı Trafik
                    if (data.masalar.isNotEmpty()) {
                        item {
                            AnalyticsTableListSection(
                                title = "Masa Bazlı Trafik",
                                icon = Icons.Default.TableRestaurant,
                                items = data.masalar
                            )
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
            onDismiss = {
                ErrorUtils.safeUiAction(context) {
                    showCustomDatePickerDialog = false
                }
            },
            onConfirm = { startCal, endCal ->
                ErrorUtils.safeUiAction(context) {
                    customStartCal = startCal
                    customEndCal = endCal
                    activeFilter = StaffDateFilter.CUSTOM
                    showCustomDatePickerDialog = false
                }
            }
        )
    }
}

@Composable
fun AnalyticsTableOrdersSection(
    groupedOrders: List<Pair<String, List<Call>>>
) {
    val context = LocalContext.current
    var expandedMasaNos by remember { mutableStateOf(setOf<String>()) }
    val dateTimeFormat = remember { java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale.forLanguageTag("tr")) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("analytics_table_orders_section"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, BorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(BrandGreenHover, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Restaurant,
                        contentDescription = null,
                        tint = BrandOffWhite,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Masa Bazlı Siparişler",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    val totalSiparis = groupedOrders.sumOf { it.second.size }
                    Text(
                        text = "${groupedOrders.size} masa · toplam $totalSiparis sipariş",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (groupedOrders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Bu tarih aralığında sipariş bulunamadı.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groupedOrders.forEach { (masaNo, orders) ->
                        val isExpanded = expandedMasaNos.contains(masaNo)

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    ErrorUtils.safeUiAction(context) {
                                        expandedMasaNos = if (isExpanded) {
                                            expandedMasaNos - masaNo
                                        } else {
                                            expandedMasaNos + masaNo
                                        }
                                    }
                                }
                                .testTag("table_orders_row_$masaNo"),
                            colors = CardDefaults.cardColors(containerColor = DarkSurface),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (isExpanded) BrandGold.copy(alpha = 0.35f) else BorderColor)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${FormatUtils.formatMasaTitle(masaNo)} — ${orders.size} sipariş",
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )

                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (isExpanded) "Daralt" else "Genişlet",
                                        tint = if (isExpanded) BrandOffWhite else TextSecondary
                                    )
                                }

                                if (isExpanded) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    HorizontalDivider(color = BorderColor, thickness = 1.dp)
                                    Spacer(modifier = Modifier.height(12.dp))

                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        orders.forEach { call ->
                                            val isApproved = call.durum == "onaylandi"
                                            val isCancelled = call.durum == "iptal"

                                            val statusBg = when {
                                                isApproved -> StatusGreen.copy(alpha = 0.15f)
                                                isCancelled -> StatusRed.copy(alpha = 0.15f)
                                                else -> BrandGreenHover
                                            }
                                            val statusColor = when {
                                                isApproved -> StatusGreen
                                                isCancelled -> StatusRed
                                                else -> BrandOffWhite
                                            }
                                            val statusText = when {
                                                isApproved -> if (call.onaylayanAd.isNotEmpty()) "Onaylandı (${call.onaylayanAd})" else "Onaylandı"
                                                isCancelled -> if (call.iptalEdenAd.isNotEmpty()) "İptal (${call.iptalEdenAd})" else "İptal"
                                                else -> "Bekliyor"
                                            }

                                            val callDate = call.createdAt?.toDate()
                                            val dateStr = if (callDate != null) dateTimeFormat.format(callDate) else "-"

                                            Card(
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = CardDefaults.cardColors(containerColor = DarkSurfaceSecondary),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, BorderColor)
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(10.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .background(statusBg, RoundedCornerShape(4.dp))
                                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                text = statusText,
                                                                color = statusColor,
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                        }

                                                        Text(
                                                            text = dateStr,
                                                            color = TextSecondary,
                                                            fontSize = 11.sp
                                                        )
                                                    }

                                                    if (isCancelled && call.iptalNedeni.isNotEmpty()) {
                                                        Spacer(modifier = Modifier.height(4.dp))
                                                        Text(
                                                            text = "İptal Nedeni: ${call.iptalNedeni}",
                                                            color = StatusRed.copy(alpha = 0.85f),
                                                            fontSize = 11.sp,
                                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                                        )
                                                    }

                                                    Spacer(modifier = Modifier.height(8.dp))

                                                    // Items
                                                    Column(
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        call.items.forEach { item ->
                                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                                Text(
                                                                    text = "${item.adet}x ${item.urunAdi}",
                                                                    color = TextPrimary,
                                                                    fontSize = 13.sp,
                                                                    fontWeight = FontWeight.Medium
                                                                )
                                                                val noteToShow = item.notTr?.takeIf { it.isNotBlank() } ?: item.notOrijinal
                                                                if (!noteToShow.isNullOrBlank()) {
                                                                    Text(
                                                                        text = "Not: $noteToShow",
                                                                        color = TealAccent,
                                                                        fontSize = 11.sp,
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
            }
        }
    }
}

@Composable
fun AnalyticsSummaryCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, BorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TealPrimary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                color = TextSecondary,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AnalyticsProductListSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    items: List<AnalyticsProductItem>
) {
    val maxClicks = remember(items) { (items.maxOfOrNull { it.tiklamaAdedi } ?: 1).coerceAtLeast(1) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, BorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(20.dp))
                Text(
                    text = title,
                    color = BrandOffWhite,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(
                        color = BorderColor,
                        thickness = 1.dp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                val progress = (item.tiklamaAdedi.toFloat() / maxClicks.toFloat()).coerceIn(0.05f, 1f)

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.urunAd.ifEmpty { "İsimsiz Ürün" },
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.kategori.isNotEmpty()) {
                                Text(
                                    text = item.kategori,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = "${item.tiklamaAdedi} tık",
                            color = BrandTextMuted,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Calm Emerald Progress Bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(DarkSurfaceSecondary)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .clip(RoundedCornerShape(3.dp))
                                .background(StatusGreen)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AnalyticsTableListSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    items: List<AnalyticsTableItem>
) {
    val maxViews = remember(items) { (items.maxOfOrNull { it.goruntulenmeAdedi } ?: 1).coerceAtLeast(1) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, BorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(20.dp))
                Text(
                    text = title,
                    color = BrandOffWhite,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(
                        color = BorderColor,
                        thickness = 1.dp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                val progress = (item.goruntulenmeAdedi.toFloat() / maxViews.toFloat()).coerceIn(0.05f, 1f)

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.masaAd.ifEmpty { "İsimsiz Masa" },
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${item.goruntulenmeAdedi} açılış",
                            color = BrandTextMuted,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Calm Emerald Progress Bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(DarkSurfaceSecondary)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .clip(RoundedCornerShape(3.dp))
                                .background(StatusGreen)
                        )
                    }
                }
            }
        }
    }
}

