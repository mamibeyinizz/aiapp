package com.example.ui


import com.example.ui.liveStatus
import com.example.ui.screenHeading
import com.example.ui.LogoutConfirmDialog
import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel
import com.example.ui.components.okunurGenislik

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

    var showLogoutDialog by remember { mutableStateOf(false) }
    if (showLogoutDialog) {
        LogoutConfirmDialog(
            onDismiss = { showLogoutDialog = false },
            onConfirm = {
                showLogoutDialog = false
                ErrorUtils.safeUiAction(context, "Çıkış yapılamadı") { viewModel.logout() }
            }
        )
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
    // Faz D: "Yeni işletme" sihirbazı (iki bayrak da açıkken + düğmesi sihirbazı açar; kapalıyken eski diyalog AYNEN).
    val wizardOn = com.example.utils.FeatureFlags.ONBOARDING_WIZARD_ENABLED && com.example.utils.FeatureFlags.ISLETME_KODU_ENABLED
    var wizardStart by remember { mutableStateOf<com.example.utils.KurulumSihirbazi.Durum?>(null) }
    var showWizard by remember { mutableStateOf(false) }
    if (showWizard) {
        OnboardingWizardDialog(viewModel, wizardStart, onDismiss = { showWizard = false; wizardStart = null })
    }

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = { Text("Şubeler", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(), color = TextPrimary) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg),
                actions = {
                    IconButton(
                        onClick = { showAnnouncementDialog = true },
                        modifier = Modifier.testTag("admin_announcement_button")
                    ) {
                        Icon(Icons.Default.Campaign, contentDescription = "Duyuru Gönder", tint = BrandGoldLight)
                    }
                    IconButton(
                        onClick = { com.example.utils.Gizlilik.politikayiAc(context) },
                        modifier = Modifier.testTag("privacy_policy_button")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = com.example.utils.Gizlilik.POLITIKA_ETIKETI, tint = TextSecondary)
                    }
                    IconButton(
                        onClick = { showLogoutDialog = true },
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
                        if (wizardOn) {
                            wizardStart = null
                            showWizard = true
                            return@safeUiAction
                        }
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
            val rosterLoaded by viewModel.rosterLoaded.collectAsStateWithLifecycle()
            if (branches.isEmpty() && !rosterLoaded) {
                Box(Modifier.fillMaxSize().testTag("branches_loading"), contentAlignment = Alignment.Center) {
                    // Dönen göstergeye ad ver: TalkBack "Şubeler yükleniyor" desin, boş odak olmasın.
                    CircularProgressIndicator(color = BrandGold, modifier = Modifier.semantics { contentDescription = "Şubeler yükleniyor" })
                }
            } else if (branches.isEmpty()) {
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
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Sağ alttaki + düğmesiyle ilk şubeyi ekleyin.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .okunurGenislik()
                        .fillMaxHeight()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 88.dp), // son kart FAB'ın altında kalmasın
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(branches, key = { it.id }) { branch ->
                        val personnelCount = remember(allUsers, branch.id) {
                            allUsers.count { it.branchId == branch.id && it.rol != "admin" }
                        }
                        BranchListCard(
                            branch = branch,
                            personnelCount = personnelCount,
                            onClick = { ErrorUtils.safeUiAction(context) { onBranchClick(branch.id) } }
                        )
                        // Faz D: yarıda kalan kurulum (kodlu, müdürsüz şube) listede görünür ve sürdürülür.
                        if (wizardOn && com.example.utils.KurulumSihirbazi.yarimKaldi(branch, allUsers)) {
                            OutlinedButton(
                                onClick = {
                                    wizardStart = com.example.utils.KurulumSihirbazi.devam(branch, allUsers)
                                    showWizard = true
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("resume_wizard_${branch.id}")
                            ) {
                                Text("${branch.ad}: kurulumu sürdür (müdür eksik)", style = MaterialTheme.typography.labelLarge)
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
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Yeni şube için isim ve web slug belirleyin.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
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
                    colors = dialogPrimaryButtonColors()
                ) {
                    if (isSubmittingBranch) {
                        CircularProgressIndicator(color = BrandGold, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Oluştur", style = MaterialTheme.typography.labelLarge)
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

/** Şube kartı açıklaması (TalkBack tek odak): "Merkez, aktif, 3 personel, GPS açık". */
internal fun branchCardDescription(name: String, active: Boolean, personnelCount: Int, gpsOn: Boolean): String =
    "$name, ${if (active) "aktif" else "pasif"}, $personnelCount personel, ${if (gpsOn) "GPS açık" else "GPS kapalı"}"

/** Admin şube listesi satırı: durumsuz, doğrudan test edilir. */
@Composable
internal fun BranchListCard(branch: com.example.data.Branch, personnelCount: Int, onClick: () -> Unit) {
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
                .clickable(onClickLabel = "Şube detayını aç", onClick = onClick)
                // Kart TEK odak: "Plus, aktif, 3 personel, GPS açık".
                .semantics { contentDescription = branchCardDescription(branch.ad, branch.aktif, personnelCount, branch.locationCheckEnabled) }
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
                        style = MaterialTheme.typography.titleMedium,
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
                            color = if (branch.aktif) StatusGreenText else TextSecondary,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                // Tek metin: dar ekranda / 1.3x yazıda satır sarar, harf harf kırılmaz.
                Text(
                    text = "@${branch.slug} · ${if (branch.locationCheckEnabled) "GPS açık" else "GPS kapalı"} · $personnelCount personel",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("branch_meta_${branch.id}")
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextSecondary)
        }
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
        title = { Text("Şube Bilgilerini Düzenle", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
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
                colors = dialogPrimaryButtonColors()
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = BrandGold, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Kaydet", style = MaterialTheme.typography.labelLarge)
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
                Text("Koordinat Belirle", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    "Haritadan aldığınız koordinatları ve vardiya yarıçapını manuel olarak belirleyin.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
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
                    isError = radiusProblem(radiusText) != null,
                    supportingText = radiusProblem(radiusText)?.let { msg -> { Text(msg) } },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandGold,
                        focusedLabelColor = BrandGoldLight,
                        unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("manual_radius_input")
                )
                if (errorText != null) {
                    Text(errorText!!, color = StatusRedText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.liveStatus())
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val lat = latText.replace(',', '.').toDoubleOrNull()
                    val lng = lngText.replace(',', '.').toDoubleOrNull()
                    val radius = radiusText.toDoubleOrNull() ?: 150.0
                    radiusProblem(radiusText)?.let { errorText = it; return@Button }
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
                colors = dialogPrimaryButtonColors()
            ) {
                Text("Kaydet", style = MaterialTheme.typography.labelLarge)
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
                Text("Şubeyi Sil?", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "\"${branch.ad}\" (@${branch.slug}) şubesini kalıcı olarak silmek istediğinize emin misiniz?",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (userCount > 0) {
                    Text(
                        text = "Dikkat: Bu şubeye bağlı $userCount personel bulunmaktadır. Bu işlem şubeyi ve bağlı tüm yönetim verilerini etkileyebilir.",
                        color = StatusAmber,
                        style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    text = "Bu işlem geri alınamaz. ${com.example.utils.IsletmeSilme.ESKI_UYARI}",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("delete_branch_legacy_warning")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = StatusRed, contentColor = BrandOffWhite),
                modifier = Modifier.testTag("confirm_delete_branch_btn")
            ) {
                Text("Şubeyi Sil", style = MaterialTheme.typography.titleMedium)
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
                Text("API Anahtarını Yenile?", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "API anahtarını yenilemek istediğinizden emin misiniz?",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Yenilendiğinde eski anahtar derhal geçersiz olacaktır. QR menü ve sunucu entegrasyonlarını yeni anahtarla güncellemeniz gerekecektir.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = dialogPrimaryButtonColors(),
                modifier = Modifier.testTag("confirm_renew_api_key_btn")
            ) {
                Text("Yenile", style = MaterialTheme.typography.labelLarge)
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
        title = { Text("Kullanıcıyı Düzenle", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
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

                Text("Rol", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                if (user.rol in com.example.utils.Roles.STATION_ROLES) {
                    // F1: yalnızca etiket. Mutfak/bar/komi rolü bu pencerede değiştirilemez; kayıt mevcut rolü korur.
                    Text(
                        "Mevcut rol: ${com.example.utils.Roles.label(user.rol)}",
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                // Kullanıcı Ekle ile AYNI ortak seçici (eşit genişlikte segmentler).
                RoleSelector(
                    roles = listOf(com.example.utils.Roles.MUDUR, com.example.utils.Roles.GARSON),
                    selected = role,
                    onSelect = { role = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim(), role) },
                colors = dialogPrimaryButtonColors()
            ) {
                Text("Kaydet", style = MaterialTheme.typography.labelLarge)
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
                Text("Kullanıcıyı Sil", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "\"${user.ad.ifBlank { user.kullaniciAdi }}\" (${com.example.utils.IsletmeKodu.kartEtiketi(user.kullaniciAdi, user.isletmeKodu)}) kullanıcısını silmek istediğinize emin misiniz?",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Kullanıcının kaydı silinir. Geri alınamaz.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Kullanıcı girişi engellenir. Aynı kullanıcı adı tekrar kullanılamayabilir; geçici ayrılıklarda pasife alın.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("delete_user_note")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = StatusRed.copy(alpha = 0.85f), contentColor = BrandOffWhite)
            ) {
                Text("Evet, Sil", style = MaterialTheme.typography.titleMedium)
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
    // Admin turu (USER_ADMIN_V2_ENABLED): başarıda şifre yalnız bu pencerede bir kez gösterilir, kapanınca tüketilir.
    var birKez by remember { mutableStateOf(com.example.utils.TekSeferlikSifre()) }
    if (birKez.birKezGoster) {
        SifreBirKezDialog(
            hesap = com.example.utils.IsletmeKodu.kartEtiketi(user.kullaniciAdi, user.isletmeKodu),
            sifre = birKez.sifre,
            onKapat = { birKez = birKez.tuket(); onDismiss() }
        )
        return
    }

    val isMinLength = newPassword.length >= 6
    val isMatch = newPassword.isNotEmpty() && newPassword == confirmPassword
    val isValid = isMinLength && isMatch

    val roleTitle = if (user.rol in com.example.utils.Roles.ALL) {
        com.example.utils.Roles.accountLabel(user.rol)
    } else {
        "Kullanıcı Hesabı"
    }

    val roleBadge = com.example.utils.Roles.label(user.rol)

    if (showConfirmModal) {
        AlertDialog(
            onDismissRequest = { showConfirmModal = false },
            containerColor = DarkSurface,
            title = { Text("Şifreyi Güncelle", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
            text = {
                Text(
                    text = "\"${user.ad.ifBlank { user.kullaniciAdi }}\" (${com.example.utils.IsletmeKodu.kartEtiketi(user.kullaniciAdi, user.isletmeKodu)}) hesabının şifresini güncellemek istediğinize emin misiniz?",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium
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
                                if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) {
                                    birKez = com.example.utils.TekSeferlikSifre(sifre = newPassword, tekrar = newPassword).kaydet()
                                    newPassword = ""; confirmPassword = ""
                                } else {
                                    onDismiss()
                                }
                            },
                            onError = { err ->
                                isSubmitting = false
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        )
                    },
                    colors = dialogPrimaryButtonColors()
                ) {
                    Text("Evet, Güncelle", style = MaterialTheme.typography.labelLarge)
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
            title = { Text("Şifre Sıfırlama Bağlantısı", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
            text = {
                Text(
                    text = "\"${com.example.utils.IsletmeKodu.hesapEpostasi(user.kullaniciAdi, user.isletmeKodu)}\" adresine şifre sıfırlama bağlantısı gönderilsin mi?",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmModal = false
                        viewModel.sendPasswordResetForUser(
                            email = com.example.utils.IsletmeKodu.hesapEpostasi(user.kullaniciAdi, user.isletmeKodu),
                            onSuccess = {
                                Toast.makeText(context, "Sıfırlama bağlantısı iletildi.", Toast.LENGTH_SHORT).show()
                            },
                            onError = { err ->
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        )
                    },
                    colors = dialogPrimaryButtonColors()
                ) {
                    Text("Gönder", style = MaterialTheme.typography.labelLarge)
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
                Text(roleTitle, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                Text("Şifre Yönetimi", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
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
                        Text(user.ad.ifBlank { user.kullaniciAdi }, color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                        Text(com.example.utils.IsletmeKodu.kartEtiketi(user.kullaniciAdi, user.isletmeKodu), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Surface(
                        color = BrandGreenHover.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.5.dp, BrandGold.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = roleBadge,
                            color = BrandGoldLight,
                            style = MaterialTheme.typography.labelMedium,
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
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                // New password input
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("Yeni Şifre") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Next),

                    visualTransformation = if (isNewPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isNewPasswordVisible = !isNewPasswordVisible }) {
                            Icon(
                                if (isNewPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (isNewPasswordVisible) "Yeni şifreyi gizle" else "Yeni şifreyi göster",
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
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Done),

                    visualTransformation = if (isConfirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isConfirmPasswordVisible = !isConfirmPasswordVisible }) {
                            Icon(
                                if (isConfirmPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (isConfirmPasswordVisible) "Şifre tekrarını gizle" else "Şifre tekrarını göster",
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

                if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) {
                    SifreUretDugmesi(
                        onUret = {
                            val s = com.example.utils.TekSeferlikSifre().uret()
                            newPassword = s.sifre; confirmPassword = s.tekrar
                            isNewPasswordVisible = true; isConfirmPasswordVisible = true
                        },
                        tag = "generate_password_btn"
                    )
                }

                // Real-time validation hints
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isMinLength) "✓ En az 6 karakter" else "• En az 6 karakter girilmeli",
                        color = if (isMinLength) StatusGreenText else TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (confirmPassword.isNotEmpty()) {
                        Text(
                            text = if (isMatch) "✓ Şifreler uyuşuyor" else "✗ Şifreler uyuşmuyor",
                            color = if (isMatch) StatusGreenText else StatusRedText,
                            style = MaterialTheme.typography.bodySmall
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
                    Text("Sıfırlama Bağlantısı Gönder", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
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
                colors = dialogPrimaryButtonColors(),
                modifier = Modifier.testTag("submit_change_password_btn")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(color = BrandGold, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Şifreyi Güncelle", style = MaterialTheme.typography.labelLarge)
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
