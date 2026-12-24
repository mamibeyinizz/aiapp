package com.example.ui

import com.example.ui.liveStatus
import com.example.ui.screenHeading
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*
import com.example.utils.DayReport
import com.example.utils.ShiftDateTimeUtils
import com.example.viewmodel.AppViewModel
import java.util.Calendar
import com.example.ui.components.okunurGenislik

/** Müdür ⋮ → "Gün Sonu Raporu" (salt okunur). Gün seçilir; hesaplar DayReport.build'de. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayReportScreen(viewModel: AppViewModel, branchId: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    BackHandler { onBack() }
    val today = remember { DayReport.dayBounds(System.currentTimeMillis()).first }
    var dayStart by remember { mutableLongStateOf(today) }
    var result by remember { mutableStateOf<DayReport.Result?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(branchId, dayStart, reloadKey) {
        result = null; error = null
        val (start, end) = DayReport.dayBounds(dayStart)
        viewModel.loadDayReport(branchId, start, end, onResult = { result = it }, onError = { error = it })
    }

    val dateFmt = remember { java.text.SimpleDateFormat("d MMMM yyyy, EEEE", java.util.Locale.forLanguageTag("tr-TR")) }
    fun shiftDay(delta: Int) {
        dayStart = DayReport.dayBounds(Calendar.getInstance().apply { timeInMillis = dayStart; add(Calendar.DAY_OF_MONTH, delta); add(Calendar.HOUR_OF_DAY, 2) }.timeInMillis).first
    }

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("Gün Sonu Raporu", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(), color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("day_report_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        },
        containerColor = DarkBg
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).okunurGenislik()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { shiftDay(-1) }, modifier = Modifier.testTag("day_report_prev")) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Önceki gün", tint = TextPrimary)
                }
                OutlinedButton(
                    onClick = {
                        val c = Calendar.getInstance().apply { timeInMillis = dayStart }
                        android.app.DatePickerDialog(context, { _, y, m, d ->
                            dayStart = DayReport.dayBounds(Calendar.getInstance().apply { set(y, m, d, 12, 0, 0) }.timeInMillis).first
                        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply {
                            datePicker.maxDate = System.currentTimeMillis()
                        }.show()
                    },
                    border = BorderStroke(1.dp, BrandGold),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("day_report_date")
                ) {
                    Text(
                        (if (dayStart == today) "Bugün · " else "") + dateFmt.format(java.util.Date(dayStart)),
                        color = BrandGold, style = MaterialTheme.typography.labelLarge
                    )
                }
                IconButton(onClick = { shiftDay(1) }, enabled = dayStart < today, modifier = Modifier.testTag("day_report_next")) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Sonraki gün",
                        tint = if (dayStart < today) TextPrimary else TextSecondary.copy(alpha = 0.4f))
                }
            }
            val r = result
            when {
                error != null -> Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error!!, color = StatusRedText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.liveStatus().testTag("day_report_error"))
                    TextButton(onClick = { reloadKey++ }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Tekrar dene", color = BrandGold, style = MaterialTheme.typography.labelLarge)
                    }
                }
                r == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = BrandGold) }
                r.isEmpty -> EmptyStateMessage(
                    icon = Icons.Default.EventBusy,
                    title = "Bu gün için kayıt yok",
                    description = "Seçili günde çağrı veya vardiya bulunmuyor.",
                    modifier = Modifier.fillMaxSize().testTag("day_report_empty")
                )
                else -> DayReportContent(r)
            }
        }
    }
}

/** Rapor gövdesi (ViewModel'siz). */
@Composable
fun DayReportContent(r: DayReport.Result, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("day_report_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (r.truncated) item {
            Text("Çok fazla çağrı: sayılar eksik olabilir.", color = StatusAmber, style = MaterialTheme.typography.bodyMedium)
        }
        item { Text("Çağrılar (${r.totalCalls})", style = MaterialTheme.typography.titleMedium, color = TextPrimary) }
        if (r.callTypes.isEmpty()) item {
            Text("Çağrı yok", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        items(r.callTypes, key = { "type_${it.tip}" }) { t ->
            ReportCard(Modifier.testTag("day_report_type_${t.tip}")) {
                Text("${DayReport.typeLabel(t.tip)} · ${t.count}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text("Onaylanan ${t.approved} · İptal ${t.cancelled}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Text("Ort. yanıt ${DayReport.formatResponse(t.avgResponseMs)} · En uzun ${DayReport.formatResponse(t.maxResponseMs)}",
                    style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
        item { Text("Personel (${r.staff.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.padding(top = 8.dp)) }
        if (r.staff.isEmpty()) item {
            Text("Vardiya veya onay yok", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        items(r.staff, key = { "staff_${it.uid}" }) { s ->
            ReportCard(Modifier.testTag("day_report_staff_${s.uid}")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.ad, style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f, fill = false))
                    if (s.corrected) Tag("düzeltildi", StatusAmber, Modifier.testTag("day_report_corrected_${s.uid}"))
                    if (s.openShift) Tag("açık", TextSecondary)
                }
                Text("Onay ${s.approvals} · Ort. yanıt ${DayReport.formatResponse(s.avgResponseMs)}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Text("Vardiya ${ShiftDateTimeUtils.formatMinutesShort(s.shiftMs)} · Mola ${ShiftDateTimeUtils.formatMinutesShort(s.breakMs)}",
                    style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun ReportCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, BorderColor),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content) }
}

@Composable
private fun Tag(text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Text(
        text, color = color, style = MaterialTheme.typography.labelSmall,
        modifier = modifier.border(1.dp, color, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
            .semantics { contentDescription = text }
    )
}
