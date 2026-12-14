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
