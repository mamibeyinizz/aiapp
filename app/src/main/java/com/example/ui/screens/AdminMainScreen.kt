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

// --- 5.2 ADMIN MAIN SCREEN ---
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AdminMainScreen(
    viewModel: AppViewModel,
    onBranchClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val branches by viewModel.branches.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var showAnnouncementDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    BackHandler {
        showExitDialog = true
    }

    if (showExitDialog) {
        ExitConfirmDialog(
            onDismiss = { showExitDialog = false },
            onConfirmExit = {
                showExitDialog = false
                (context as? Activity)?.finish()
            }
        )
    }

    var branchName by remember { mutableStateOf("") }
    var branchSlug by remember { mutableStateOf("") }

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("Şubeler", fontWeight = FontWeight.Bold, color = TextPrimary) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg),
                actions = {
                    IconButton(
                        onClick = { showAnnouncementDialog = true },
                        modifier = Modifier.testTag("admin_announcement_button")
                    ) {
                        Icon(Icons.Default.Campaign, contentDescription = "Duyuru Gönder", tint = BrandGoldLight)
                    }
                    IconButton(
                        onClick = {
                            ErrorUtils.safeUiAction(context, "Çıkış yapılamadı") {
                                viewModel.logout()
                            }
                        },
                        modifier = Modifier.testTag("logout_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Çıkış Yap", tint = TextSecondary)
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    ErrorUtils.safeUiAction(context) {
                        branchName = ""
                        branchSlug = ""
                        showAddDialog = true
                    }
                },
                containerColor = BrandGreenHover,
                contentColor = BrandOffWhite,
                shape = CircleShape,
                modifier = Modifier
                    .testTag("add_branch_fab")
                    .border(1.dp, BrandGold.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Şube Ekle", tint = BrandOffWhite)
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(DarkBg)
        ) {
            if (branches.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Storefront,
                        contentDescription = null,
                        tint = TextSecondary.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Henüz şube eklenmemiş",
                        color = TextSecondary,
                        fontSize = 16.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(branches, key = { it.id }) { branch ->
                        val personnelCount = remember(allUsers, branch.id) {
                            allUsers.count { it.branchId == branch.id && it.rol != "admin" }
                        }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("branch_card_${branch.id}"),
                            colors = CardDefaults.cardColors(containerColor = DarkSurface),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BorderColor.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        ErrorUtils.safeUiAction(context) {
                                            onBranchClick(branch.id)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .background(BrandGreenHover, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Store, contentDescription = null, tint = BrandOffWhite, modifier = Modifier.size(22.dp))
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = branch.ad,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .background(
                                                    if (branch.aktif) StatusGreen.copy(alpha = 0.15f) else DarkSurfaceSecondary,
                                                    RoundedCornerShape(6.dp)
                                                )
                                                .border(
                                                    0.5.dp,
                                                    if (branch.aktif) StatusGreen.copy(alpha = 0.5f) else BorderColor.copy(alpha = 0.4f),
                                                    RoundedCornerShape(6.dp)
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = if (branch.aktif) "Aktif" else "Pasif",
                                                color = if (branch.aktif) StatusGreen else TextSecondary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "@${branch.slug}",
                                            color = TextSecondary,
                                            fontSize = 12.sp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("•", color = TextSecondary.copy(alpha = 0.4f), fontSize = 11.sp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (branch.locationCheckEnabled) "GPS Açık" else "GPS Kapalı",
                                            color = if (branch.locationCheckEnabled) BrandGoldLight.copy(alpha = 0.9f) else TextSecondary.copy(alpha = 0.7f),
                                            fontSize = 11.sp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("•", color = TextSecondary.copy(alpha = 0.4f), fontSize = 11.sp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "$personnelCount Personel",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(Icons.Default.ChevronRight, contentDescription = "Detay", tint = TextSecondary.copy(alpha = 0.6f))
                            }
                        }
                    }
                }
            }
        }
    }

    // Add Branch Dialog (with double-tap prevention & uniqueness check)
    if (showAddDialog) {
        var isSubmittingBranch by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = {
                if (!isSubmittingBranch) {
                    showAddDialog = false
                }
            },
            containerColor = DarkSurface,
            title = {
                Text(
                    text = "Yeni Şube Oluştur",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Yeni şube için isim ve web slug belirleyin.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = branchName,
                        onValueChange = { branchName = it },
                        label = { Text("Şube Adı") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BrandGold,
                            focusedLabelColor = BrandGoldLight,
                            unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("dialog_branch_name_input")
                    )
                    OutlinedTextField(
                        value = branchSlug,
                        onValueChange = { branchSlug = it.lowercase().trim().replace(" ", "-") },
                        label = { Text("Slug (örn: merkez-sube)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BrandGold,
                            focusedLabelColor = BrandGoldLight,
                            unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("dialog_branch_slug_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = branchName.trim()
                        val slug = branchSlug.trim()
                        if (name.isEmpty() || slug.isEmpty()) {
                            Toast.makeText(context, "Lütfen tüm alanları doldurun.", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        isSubmittingBranch = true
                        viewModel.addBranch(
                            ad = name,
                            slug = slug,
                            onSuccess = {
                                isSubmittingBranch = false
                                showAddDialog = false
                                Toast.makeText(context, "Şube başarıyla oluşturuldu.", Toast.LENGTH_SHORT).show()
                            },
                            onError = { err ->
                                isSubmittingBranch = false
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        )
                    },
                    enabled = !isSubmittingBranch,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f))
                ) {
                    if (isSubmittingBranch) {
                        CircularProgressIndicator(color = BrandGold, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Oluştur", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddDialog = false },
                    enabled = !isSubmittingBranch
                ) {
                    Text("Vazgeç", color = TextSecondary)
                }
            }
        )
    }

    if (showAnnouncementDialog) {
        SendAnnouncementDialog(
            viewModel = viewModel,
            branchId = "all",
            onDismiss = { showAnnouncementDialog = false }
        )
    }
}

// --- 5.2.1 BRANCH DETAIL SCREEN & ADMIN DIALOGS ---

@Composable
fun EditBranchDialog(
    branch: Branch,
    viewModel: AppViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by remember(branch) { mutableStateOf(branch.ad) }
    var slug by remember(branch) { mutableStateOf(branch.slug) }
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text("Şube Bilgilerini Düzenle", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Şube Adı") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandGold,
                        focusedLabelColor = BrandGoldLight,
                        unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("edit_branch_name_input")
                )
                OutlinedTextField(
                    value = slug,
                    onValueChange = { slug = it.lowercase().trim().replace(" ", "-") },
                    label = { Text("Slug (örn: merkez-sube)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandGold,
                        focusedLabelColor = BrandGoldLight,
                        unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("edit_branch_slug_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank() || slug.isBlank()) {
                        Toast.makeText(context, "Tüm alanları doldurun.", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isSaving = true
                    viewModel.updateBranch(
                        branchId = branch.id,
                        ad = name.trim(),
                        slug = slug.trim(),
                        onSuccess = {
                            isSaving = false
                            Toast.makeText(context, "Şube güncellendi.", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        onError = { err ->
                            isSaving = false
                            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                        }
                    )
                },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f))
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = BrandGold, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Kaydet", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ManualLocationDialog(
    initialLat: Double?,
    initialLng: Double?,
    initialRadius: Double?,
    onConfirm: (lat: Double, lng: Double, radius: Double) -> Unit,
    onDismiss: () -> Unit
) {
    var latText by remember { mutableStateOf(initialLat?.let { String.format(java.util.Locale.US, "%.5f", it) } ?: "") }
    var lngText by remember { mutableStateOf(initialLng?.let { String.format(java.util.Locale.US, "%.5f", it) } ?: "") }
    var radiusText by remember { mutableStateOf((initialRadius ?: 150.0).toInt().toString()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Koordinat Belirle", color = TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Haritadan aldığınız koordinatları ve vardiya yarıçapını manuel olarak belirleyin.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = latText,
                    onValueChange = { latText = it; errorText = null },
                    label = { Text("Enlem (Latitude, örn: 41.0082)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandGold,
                        focusedLabelColor = BrandGoldLight,
                        unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("manual_lat_input")
                )
                OutlinedTextField(
                    value = lngText,
                    onValueChange = { lngText = it; errorText = null },
                    label = { Text("Boylam (Longitude, örn: 28.9784)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandGold,
                        focusedLabelColor = BrandGoldLight,
                        unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("manual_lng_input")
                )
                OutlinedTextField(
                    value = radiusText,
                    onValueChange = { radiusText = it.filter { ch -> ch.isDigit() }; errorText = null },
                    label = { Text("Vardiya İzin Yarıçapı (Metre)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandGold,
                        focusedLabelColor = BrandGoldLight,
                        unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("manual_radius_input")
                )
                if (errorText != null) {
                    Text(errorText!!, color = StatusRed, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val lat = latText.replace(',', '.').toDoubleOrNull()
                    val lng = lngText.replace(',', '.').toDoubleOrNull()
                    val radius = radiusText.toDoubleOrNull() ?: 150.0
                    if (lat == null || lat < -90.0 || lat > 90.0) {
                        errorText = "Geçerli bir enlem değeri girin (-90 ile +90 arası)"
                        return@Button
                    }
                    if (lng == null || lng < -180.0 || lng > 180.0) {
                        errorText = "Geçerli bir boylam değeri girin (-180 ile +180 arası)"
                        return@Button
                    }
                    onConfirm(lat, lng, radius)
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f))
            ) {
                Text("Kaydet", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ConfirmDeleteBranchDialog(
    branch: Branch,
    userCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StatusRed, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Şubeyi Sil?", color = TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "\"${branch.ad}\" (@${branch.slug}) şubesini kalıcı olarak silmek istediğinize emin misiniz?",
                    color = TextPrimary,
                    fontSize = 14.sp
                )
                if (userCount > 0) {
                    Text(
                        text = "Dikkat: Bu şubeye bağlı $userCount personel bulunmaktadır. Bu işlem şubeyi ve bağlı tüm yönetim verilerini etkileyebilir.",
                        color = StatusAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    text = "Bu işlem geri alınamaz.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = StatusRed, contentColor = BrandOffWhite),
                modifier = Modifier.testTag("confirm_delete_branch_btn")
            ) {
                Text("Şubeyi Sil", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ConfirmRenewApiKeyDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Key, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("API Anahtarını Yenile?", color = TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "API anahtarını yenilemek istediğinizden emin misiniz?",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "Yenilendiğinde eski anahtar derhal geçersiz olacaktır. QR menü ve sunucu entegrasyonlarını yeni anahtarla güncellemeniz gerekecektir.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f)),
                modifier = Modifier.testTag("confirm_renew_api_key_btn")
            ) {
                Text("Yenile", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç", color = TextSecondary)
            }
        }
    )
}

@Composable
fun EditUserDialog(
    user: User,
    onConfirm: (newName: String, newRole: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(user) { mutableStateOf(user.ad) }
    var role by remember(user) { mutableStateOf(user.rol.ifEmpty { "garson" }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text("Personel Bilgilerini Düzenle", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Ad Soyad") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandGold,
                        focusedLabelColor = BrandGoldLight,
                        unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("edit_user_name_input")
                )

                Text("Rol Seçimi:", color = TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { role = "mudur" },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (role == "mudur") BrandGreenHover else DarkSurfaceSecondary,
                            contentColor = if (role == "mudur") BrandGoldLight else TextSecondary
                        ),
                        border = BorderStroke(1.dp, if (role == "mudur") BrandGold.copy(alpha = 0.6f) else BorderColor.copy(alpha = 0.3f)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Müdür", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { role = "garson" },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (role == "garson") BrandGreenHover else DarkSurfaceSecondary,
                            contentColor = if (role == "garson") BrandOffWhite else TextSecondary
                        ),
                        border = BorderStroke(1.dp, if (role == "garson") BrandGold.copy(alpha = 0.6f) else BorderColor.copy(alpha = 0.3f)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Garson", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim(), role) },
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f))
            ) {
                Text("Kaydet", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ConfirmDeleteUserDialog(
    user: User,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StatusRed, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Kullanıcıyı Sil", color = TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "\"${user.ad.ifBlank { user.kullaniciAdi }}\" (@${user.kullaniciAdi}) kullanıcısını silmek istediğinize emin misiniz?",
                    color = TextPrimary,
                    fontSize = 14.sp
                )
                Text(
                    text = "Bu işlem kullanıcının hesabını ve sisteme erişimini tamamen sonlandırır. Geri alınamaz.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = StatusRed.copy(alpha = 0.85f), contentColor = BrandOffWhite)
            ) {
                Text("Evet, Sil", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç", color = TextSecondary)
            }
        }
    )
}

@Composable
fun UserPasswordDialog(
    user: User,
    viewModel: AppViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var isNewPasswordVisible by remember { mutableStateOf(false) }
    var isConfirmPasswordVisible by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var showConfirmModal by remember { mutableStateOf(false) }
    var showResetConfirmModal by remember { mutableStateOf(false) }

    val isMinLength = newPassword.length >= 6
    val isMatch = newPassword.isNotEmpty() && newPassword == confirmPassword
    val isValid = isMinLength && isMatch

    val roleTitle = when (user.rol) {
        "mudur" -> "Müdür Hesabı"
        "garson" -> "Garson Hesabı"
        else -> "Kullanıcı Hesabı"
    }

    val roleBadge = when (user.rol) {
        "mudur" -> "Müdür"
        "garson" -> "Garson"
        else -> "Personel"
    }

    if (showConfirmModal) {
        AlertDialog(
            onDismissRequest = { showConfirmModal = false },
            containerColor = DarkSurface,
            title = { Text("Şifreyi Güncelle", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "\"${user.ad.ifBlank { user.kullaniciAdi }}\" (@${user.kullaniciAdi}) hesabının şifresini güncellemek istediğinize emin misiniz?",
                    color = TextPrimary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmModal = false
                        isSubmitting = true
                        viewModel.updateUserPassword(
                            user = user,
                            newPassword = newPassword,
                            onSuccess = {
                                isSubmitting = false
                                Toast.makeText(context, "Şifre başarıyla güncellendi.", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            },
                            onError = { err ->
                                isSubmitting = false
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f))
                ) {
                    Text("Evet, Güncelle", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmModal = false }) {
                    Text("Geri", color = TextSecondary)
                }
            }
        )
    }

    if (showResetConfirmModal) {
        AlertDialog(
            onDismissRequest = { showResetConfirmModal = false },
            containerColor = DarkSurface,
            title = { Text("Şifre Sıfırlama Bağlantısı", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "\"${user.kullaniciAdi}@qrservis.local\" adresine şifre sıfırlama bağlantısı gönderilsin mi?",
                    color = TextPrimary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmModal = false
                        viewModel.sendPasswordResetForUser(
                            email = user.kullaniciAdi,
                            onSuccess = {
                                Toast.makeText(context, "Sıfırlama bağlantısı iletildi.", Toast.LENGTH_SHORT).show()
                            },
                            onError = { err ->
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f))
                ) {
                    Text("Gönder", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmModal = false }) {
                    Text("Geri", color = TextSecondary)
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Column {
                Text(roleTitle, color = TextSecondary, fontSize = 12.sp)
                Text("Şifre Yönetimi", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // User info header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkBg.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(BrandGreenHover, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (user.rol == "mudur") Icons.Default.AdminPanelSettings else Icons.Default.Person,
                            contentDescription = null,
                            tint = BrandGoldLight,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(user.ad.ifBlank { user.kullaniciAdi }, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("@${user.kullaniciAdi}", color = TextSecondary, fontSize = 12.sp)
                    }
                    Surface(
                        color = BrandGreenHover.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.5.dp, BrandGold.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = roleBadge,
                            color = BrandGoldLight,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                // Security notice banner (Strict security: Never show or store current password)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BrandGreenHover.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                        .border(0.5.dp, BrandGold.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Güvenlik gereği mevcut şifre görüntülenemez.",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                // New password input
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("Yeni Şifre") },
                    singleLine = true,
                    visualTransformation = if (isNewPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isNewPasswordVisible = !isNewPasswordVisible }) {
                            Icon(
                                if (isNewPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (isNewPasswordVisible) "Gizle" else "Göster",
                                tint = TextSecondary
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandGold,
                        focusedLabelColor = BrandGoldLight,
                        unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("new_password_input")
                )

                // Confirm password input (Yeni Şifre Tekrar)
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("Yeni Şifre Tekrar") },
                    singleLine = true,
                    visualTransformation = if (isConfirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isConfirmPasswordVisible = !isConfirmPasswordVisible }) {
                            Icon(
                                if (isConfirmPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (isConfirmPasswordVisible) "Gizle" else "Göster",
                                tint = TextSecondary
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = if (confirmPassword.isNotEmpty() && !isMatch) StatusRed else BrandGold,
                        focusedLabelColor = if (confirmPassword.isNotEmpty() && !isMatch) StatusRed else BrandGoldLight,
                        unfocusedBorderColor = if (confirmPassword.isNotEmpty() && !isMatch) StatusRed.copy(alpha = 0.7f) else BorderColor.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("confirm_password_input")
                )

                // Real-time validation hints
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isMinLength) "✓ En az 6 karakter" else "• En az 6 karakter girilmeli",
                        color = if (isMinLength) StatusGreen else TextSecondary,
                        fontSize = 11.sp
                    )
                    if (confirmPassword.isNotEmpty()) {
                        Text(
                            text = if (isMatch) "✓ Şifreler uyuşuyor" else "✗ Şifreler uyuşmuyor",
                            color = if (isMatch) StatusGreen else StatusRed,
                            fontSize = 11.sp
                        )
                    }
                }

                // Password Reset link option
                TextButton(
                    onClick = { showResetConfirmModal = true },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Icon(Icons.Default.MailOutline, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextSecondary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sıfırlama Bağlantısı Gönder", color = TextSecondary, fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isValid) {
                        showConfirmModal = true
                    }
                },
                enabled = isValid && !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                border = BorderStroke(1.dp, if (isValid) BrandGold.copy(alpha = 0.6f) else BorderColor.copy(alpha = 0.3f)),
                modifier = Modifier.testTag("submit_change_password_btn")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(color = BrandGold, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Şifreyi Güncelle", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ManagerPasswordDialog(
    user: User,
    viewModel: AppViewModel,
    onDismiss: () -> Unit
) {
    UserPasswordDialog(user = user, viewModel = viewModel, onDismiss = onDismiss)
}
