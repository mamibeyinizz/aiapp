package com.example.ui

import com.example.ui.liveStatus
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Shift
import com.example.data.User
import com.example.ui.theme.*
import com.example.utils.ActiveToggle
import com.example.ui.ActiveSwitchRow
import com.example.utils.ErrorUtils
import com.example.utils.ForgottenShift
import com.example.utils.Roles
import com.example.utils.TeamRoster
import com.example.viewmodel.AppViewModel
import java.util.Calendar

/**
 * Müdür "Ekip" sekmesi (eski Garsonlar + Personel). Satır: ad, @kullanıcı, rol, durum rozeti, aktif/pasif (onaylı),
 * sil (onaylı), 12 sa+ açık vardiyada "Vardiyayı kapat". Ekran başına TEK zamanlayıcı (30 sn); değer yalnızca
 * yapraklarda (rozet, kapat düğmesi) okunur, liste yeniden çizilmez. Sıralama zamandan bağımsızdır (TeamRoster.sort).
 */
@Composable
fun TeamTab(viewModel: AppViewModel) {
    val waiters by viewModel.waiters.collectAsStateWithLifecycle()
    val rosterLoaded by viewModel.rosterLoaded.collectAsStateWithLifecycle()
    val branchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val activeShifts by viewModel.branchActiveShifts.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(TEAM_TICK_MS)
            now.longValue = System.currentTimeMillis()
        }
    }
    DisposableEffect(branchId) {
        if (branchId.isNotEmpty()) viewModel.startBranchActiveShiftsListener(branchId)
        onDispose { viewModel.stopBranchActiveShiftsListener() }
    }

    var detailFor by remember { mutableStateOf<User?>(null) }
    detailFor?.let { u ->
        BackHandler { detailFor = null }
        Box(Modifier.fillMaxSize().background(DarkBg)) {
            GarsonShiftDetailContent(viewModel = viewModel, garson = u, onBackClick = { detailFor = null })
        }
        return
    }

    val sorted = remember(waiters, activeShifts) { TeamRoster.sort(waiters, activeShifts) }
    var showAddDialog by remember { mutableStateOf(false) }
    var waiterToDelete by remember { mutableStateOf<User?>(null) }
    // Admin turu (USER_ADMIN_V2_ENABLED): yönet, tam silme, şifre bir kez gösterim.
    var manageFor by remember { mutableStateOf<User?>(null) }
    var fullDeleteFor by remember { mutableStateOf<User?>(null) }
    var passwordFor by remember { mutableStateOf<User?>(null) }
    var createdPassword by remember { mutableStateOf(com.example.utils.TekSeferlikSifre()) }
    var createdAccount by remember { mutableStateOf("") }
    var activeChange by remember { mutableStateOf<Pair<User, Boolean>?>(null) }
    var closeFor by remember { mutableStateOf<Pair<User, Shift>?>(null) }
    val applyActive: (User, Boolean) -> Unit = { u, newStatus ->
        viewModel.updateUserActiveStatus(
            uid = u.uid,
            aktif = newStatus,
            onSuccess = { Toast.makeText(context, ActiveToggle.userResultMessage(newStatus), Toast.LENGTH_SHORT).show() },
            onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
        )
    }

    var waiterAd by remember { mutableStateOf("") }
    var waiterRol by remember { mutableStateOf(Roles.GARSON) }
    // Bayrak kapalıyken yalnızca garson (eski davranış); açıkken garson/mutfak/bar/komi. Müdür/admin seçilemez.
    val creatableRoles = Roles.creatableRoles(Roles.MUDUR, com.example.utils.FeatureFlags.USE_CLOUD_USER_CREATE)
        .filter { it != Roles.MUDUR }
    var waiterUsername by remember { mutableStateOf("") }
    var waiterSifre by remember { mutableStateOf("") }
    var waiterSifreVisible by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DarkBg,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    ErrorUtils.safeUiAction(context) {
                        waiterAd = ""; waiterUsername = ""; waiterSifre = ""
                        showAddDialog = true
                    }
                },
                containerColor = BrandGreenHover,
                contentColor = BrandOffWhite,
                shape = CircleShape,
                modifier = Modifier.testTag("add_waiter_fab").border(1.dp, BrandGold.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Garson Ekle", tint = BrandOffWhite)
            }
        }
    ) { paddingValues ->
        Box(Modifier.fillMaxSize().padding(paddingValues).background(DarkBg)) {
            when {
                sorted.isEmpty() && !rosterLoaded -> Box(Modifier.fillMaxSize().testTag("waiters_loading"), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = BrandGold)
                }
                sorted.isEmpty() -> EmptyStateMessage(
                    icon = Icons.Default.PeopleOutline,
                    title = "Henüz ekip üyesi yok",
                    description = "Sağ alttaki + düğmesiyle ekleyin.",
                    modifier = Modifier.fillMaxSize().testTag("team_empty")
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("team_list"),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sorted, key = { it.uid }) { u ->
                        TeamMemberCard(
                            user = u,
                            shift = activeShifts[u.uid],
                            now = now,
                            onOpen = { detailFor = u },
                            onToggleActive = { v ->
                                // Pasife alma onaylı, aktifleştirme onaysız (admin ekranıyla aynı karar: ActiveToggle).
                                if (ActiveToggle.requiresConfirmation(v)) activeChange = u to v else applyActive(u, v)
                            },
                            onDelete = { if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) fullDeleteFor = u else waiterToDelete = u },
                            onCloseShift = { s -> closeFor = u to s },
                            onManage = if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) ({ manageFor = u }) else null
                        )
                    }
                }
            }
        }
    }

    activeChange?.let { (u, newStatus) ->
        // Aktifleştirme için onay yok (userConfirmation null): pencere yalnızca pasife almada açılır.
        ActiveToggle.userConfirmation(TeamRoster.displayName(u), newStatus)?.let { c ->
            ConfirmActionDialog(
                title = c.title,
                message = c.message,
                confirmLabel = c.confirmLabel,
                destructive = true,
                tagPrefix = "team_active",
                onDismiss = { activeChange = null },
                onConfirm = {
                    activeChange = null
                    applyActive(u, newStatus)
                }
            )
        }
    }

    closeFor?.let { (u, s) ->
        ForceCloseShiftDialog(
            name = TeamRoster.displayName(u),
            shift = s,
            onDismiss = { closeFor = null },
            onConfirm = { endMs, onFailed ->
                viewModel.closeForgottenShift(
                    shift = s, endMs = endMs,
                    onSuccess = { closeFor = null; Toast.makeText(context, "Vardiya kapatıldı.", Toast.LENGTH_SHORT).show() },
                    onError = { msg -> onFailed(); Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
                )
            }
        )
    }

    manageFor?.let { u ->
        KullaniciYonetDialog(
            user = u,
            viewModel = viewModel,
            isAdmin = false,
            vardiyada = activeShifts.containsKey(u.uid),
            onSifre = if (com.example.utils.FeatureFlags.PASSWORD_UPDATE_ENABLED) ({ manageFor = null; passwordFor = u }) else null,
            onSil = { manageFor = null; fullDeleteFor = u },
            onDismiss = { manageFor = null }
        )
    }
    fullDeleteFor?.let { u -> TamSilmeDialog(user = u, viewModel = viewModel, onDismiss = { fullDeleteFor = null }) }
    passwordFor?.let { u -> UserPasswordDialog(user = u, viewModel = viewModel, onDismiss = { passwordFor = null }) }
    if (createdPassword.birKezGoster) {
        SifreBirKezDialog(hesap = createdAccount, sifre = createdPassword.sifre, onKapat = { createdPassword = createdPassword.tuket(); createdAccount = "" })
    }

    waiterToDelete?.let { target ->
        ConfirmActionDialog(
            title = "Personeli Sil",
            message = "${TeamRoster.displayName(target)} silinsin mi? Bu işlem geri alınamaz.",
            confirmLabel = "Sil",
            tagPrefix = "team_delete",
            onDismiss = { waiterToDelete = null },
            onConfirm = {
                waiterToDelete = null
                ErrorUtils.safeUiAction(context, "Personel silinirken hata oluştu") {
                    viewModel.deleteUser(
                        uid = target.uid,
                        onSuccess = { Toast.makeText(context, "Personel silindi.", Toast.LENGTH_SHORT).show() },
                        onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
                    )
                }
            }
        )
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = DarkSurface,
            title = { Text("Garson Ekle", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                    if (creatableRoles.size > 1) {
                        RoleSelector(roles = creatableRoles, selected = waiterRol, onSelect = { waiterRol = it })
                    }
                    OutlinedTextField(
                        value = waiterAd,
                        onValueChange = { waiterAd = it },
                        label = { Text("Garson Adı") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words, imeAction = androidx.compose.ui.text.input.ImeAction.Next),

                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealPrimary,
                            focusedLabelColor = TealPrimary,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("dialog_waiter_ad_input")
                    )
                    OutlinedTextField(
                        value = waiterUsername,
                        onValueChange = { waiterUsername = it.lowercase().trim() },
                        label = { Text("Kullanıcı Adı") },
                        supportingText = { Text(com.example.utils.CredentialRules.USERNAME_HINT) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None, keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii, imeAction = androidx.compose.ui.text.input.ImeAction.Next),

                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealPrimary,
                            focusedLabelColor = TealPrimary,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f),
                            focusedSupportingTextColor = TextSecondary,
                            unfocusedSupportingTextColor = TextSecondary
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("dialog_waiter_username_input")
                    )
                    OutlinedTextField(
                        value = waiterSifre,
                        onValueChange = { waiterSifre = it },
                        label = { Text("Şifre") },
                        supportingText = { Text(com.example.utils.CredentialRules.PASSWORD_HINT) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        visualTransformation = if (waiterSifreVisible) androidx.compose.ui.text.input.VisualTransformation.None
                            else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { waiterSifreVisible = !waiterSifreVisible }, modifier = Modifier.testTag("dialog_waiter_password_toggle")) {
                                Icon(
                                    if (waiterSifreVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (waiterSifreVisible) "Şifreyi gizle" else "Şifreyi göster",
                                    tint = TextSecondary
                                )
                            }
                        },

                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealPrimary,
                            focusedLabelColor = TealPrimary,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f),
                            focusedSupportingTextColor = TextSecondary,
                            unfocusedSupportingTextColor = TextSecondary
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("dialog_waiter_password_input")
                    )
                    if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) {
                        SifreUretDugmesi(
                            onUret = { waiterSifre = com.example.utils.TekSeferlikSifre().uret().sifre; waiterSifreVisible = true },
                            tag = "dialog_waiter_generate_password"
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        ErrorUtils.safeUiAction(context, "Garson eklenirken hata oluştu") {
                            val trimmedAd = waiterAd.trim()
                            val trimmedUser = waiterUsername.trim()
                            val trimmedPass = waiterSifre.trim()
                            if (trimmedAd.isEmpty() || trimmedUser.isEmpty() || trimmedPass.isEmpty()) {
                                Toast.makeText(context, "Lütfen tüm alanları doldurunuz.", Toast.LENGTH_SHORT).show()
                            } else if (branchId.isEmpty()) {
                                Toast.makeText(context, "Şube bilgisi bulunamadı.", Toast.LENGTH_SHORT).show()
                            } else {
                                viewModel.addUser(
                                    branchId = branchId,
                                    ad = trimmedAd,
                                    kullaniciAdi = trimmedUser,
                                    sifre = trimmedPass,
                                    rol = waiterRol.takeIf { it in creatableRoles } ?: Roles.GARSON,
                                    onSuccess = {
                                        showAddDialog = false
                                        Toast.makeText(context, "Garson başarıyla oluşturuldu.", Toast.LENGTH_SHORT).show()
                                        if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) {
                                            createdAccount = trimmedUser
                                            createdPassword = com.example.utils.TekSeferlikSifre(sifre = trimmedPass, tekrar = trimmedPass).kaydet()
                                            waiterSifre = ""
                                        }
                                    },
                                    onError = {
                                        Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                                    }
                                )
                            }
                        }
                    },
                    colors = dialogPrimaryButtonColors(),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Oluştur", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    ErrorUtils.safeUiAction(context) {
                        showAddDialog = false
                    }
                }) {
                    Text("Vazgeç", color = TextSecondary)
                }
            }
        )
    }
}

internal const val TEAM_TICK_MS = 30_000L

/** Satır açıklaması (TalkBack tek odak): "Mehmet, Garson, vardiyada değil" / "…, Vardiyada, 3 sa 12 dk"; pasifse sonuna "hesap pasif". */
internal fun teamMemberDescription(name: String, roleLabel: String, status: String, elapsed: String?, active: Boolean): String =
    listOfNotNull(name, roleLabel, status.replaceFirstChar { it.lowercase() }, elapsed, if (active) null else "hesap pasif").joinToString(", ")

@Composable
internal fun TeamMemberCard(
    user: User,
    shift: Shift?,
    now: LongState,
    onOpen: () -> Unit,
    onToggleActive: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onCloseShift: (Shift) -> Unit,
    onManage: (() -> Unit)? = null,
) {
    val name = TeamRoster.displayName(user)
    Card(
        modifier = Modifier.fillMaxWidth().testTag("team_member_${user.uid}"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, BorderColor),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp).alpha(if (user.aktif) 1f else 0.6f)) {
            // Kart bilgisi TEK odak (ad, rol, vardiya durumu birlikte); Aktif anahtarı ve silme/kapatma düğmeleri ayrı odak.
            val (statusText, elapsedText) = personelStatusText(shift, now.longValue)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 12.dp)
                    .clickable(onClickLabel = "Vardiya geçmişini aç") { onOpen() }
                    .semantics { contentDescription = teamMemberDescription(name, Roles.label(user.rol), statusText, elapsedText, user.aktif) }
                    .testTag("team_member_info_${user.uid}")
            ) {
                Column(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(name, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(com.example.utils.IsletmeKodu.kartEtiketi(user.kullaniciAdi, user.isletmeKodu), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                        Text(
                            Roles.label(user.rol), color = BrandGoldLight, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.border(1.dp, BrandGold.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp).testTag("team_role_${user.uid}")
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                PersonelStatusBadge(activeShift = shift, now = now)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ActiveSwitchRow(
                    name = name,
                    checked = user.aktif,
                    onChange = { onToggleActive(it) },
                    tag = "team_active_switch_${user.uid}"
                )
                Spacer(Modifier.weight(1f))
                ForceCloseAction(user.uid, name, shift, now, onCloseShift)
                if (onManage != null) {
                    IconButton(onClick = onManage, modifier = Modifier.testTag("team_manage_button_${user.uid}")) {
                        Icon(Icons.Default.ManageAccounts, contentDescription = "$name hesabını yönet", tint = BrandGoldLight)
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_waiter_button_${user.uid}")) {
                    Icon(Icons.Default.Delete, contentDescription = "$name kullanıcısını sil", tint = StatusRedText)
                }
            }
        }
    }
}

/** 12 sa+ açık vardiyada "Vardiyayı kapat". Zaman yalnızca burada okunur. */
@Composable
private fun ForceCloseAction(uid: String, name: String, shift: Shift?, now: LongState, onCloseShift: (Shift) -> Unit) {
    if (shift == null || !ForgottenShift.canClose(shift, now.longValue)) return
    TextButton(
        onClick = { onCloseShift(shift) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("team_close_shift_$uid")
            .semantics { contentDescription = "$name için vardiyayı kapat" }
    ) { Text("Vardiyayı kapat", color = StatusAmber, style = MaterialTheme.typography.labelLarge) }
}

/**
 * Unutulmuş vardiyayı kapatma penceresi: gün (başlangıç günü → bugün) + saat seçilir.
 * Geçerlilik: başlangıçtan sonra, şimdiden önce (ForgottenShift.validate). Varsayılan: başlangıç + 8 sa (şimdiyi geçerse şimdi).
 */
@Composable
private fun ForceCloseShiftDialog(name: String, shift: Shift, onDismiss: () -> Unit, onConfirm: (endMs: Long, onFailed: () -> Unit) -> Unit) {
    val context = LocalContext.current
    val startMs = shift.baslangic?.toDate()?.time ?: return
    val openedAt = remember { System.currentTimeMillis() }
    val breakStartMs = shift.molaBaslangic?.toDate()?.time?.takeIf { shift.molada }
    var endMs by remember(shift.id) { mutableLongStateOf(ForgottenShift.defaultEndMs(startMs, openedAt, breakStartMs)) }
    var busy by remember { mutableStateOf(false) }
    val days = remember(startMs, openedAt) { dayStartsBetween(startMs, openedAt) }
    val error = ForgottenShift.validate(startMs, endMs, System.currentTimeMillis(), breakStartMs)
    val fmt = remember { java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.forLanguageTag("tr-TR")) }
    val dayFmt = remember { java.text.SimpleDateFormat("d MMM EEE", java.util.Locale.forLanguageTag("tr-TR")) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = DarkSurface,
        title = { Text("Vardiyayı kapat", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text("$name · başlangıç ${fmt.format(java.util.Date(startMs))}", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                Text("Bitiş günü", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(days) { dayStart ->
                        val selected = endMs in dayStart until dayStart + 24 * 3600_000L
                        FilterChip(
                            selected = selected,
                            onClick = { endMs = withDay(endMs, dayStart) },
                            label = { Text(dayFmt.format(java.util.Date(dayStart)), style = MaterialTheme.typography.labelLarge) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("close_shift_day_$dayStart")
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        val c = Calendar.getInstance().apply { timeInMillis = endMs }
                        android.app.TimePickerDialog(context, { _, h, m ->
                            endMs = Calendar.getInstance().apply {
                                timeInMillis = endMs; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m)
                                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
                    },
                    border = BorderStroke(1.dp, BrandGold),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("close_shift_time")
                ) { Text("Bitiş: ${fmt.format(java.util.Date(endMs))}", color = BrandGold, style = MaterialTheme.typography.labelLarge) }
                if (shift.molada) {
                    Text("Açık mola da aynı saatle kapanır.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (error != null) {
                    Text(error, color = StatusRedText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.liveStatus().testTag("close_shift_error"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { busy = true; onConfirm(endMs) { busy = false } },
                enabled = error == null && !busy,
                colors = dialogPrimaryButtonColors(),
                modifier = Modifier.heightIn(min = 48.dp).testTag("close_shift_confirm")
            ) { Text("Kapat", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Vazgeç", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

/** [fromMs] gününden [toMs] gününe (dahil) yerel gün başlangıçları. */
internal fun dayStartsBetween(fromMs: Long, toMs: Long): List<Long> {
    val c = Calendar.getInstance().apply {
        timeInMillis = fromMs; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val out = mutableListOf<Long>()
    while (c.timeInMillis <= toMs && out.size < 3) { out += c.timeInMillis; c.add(Calendar.DAY_OF_MONTH, 1) }
    return out
}

/** [ms]'nin saat:dakikasını koruyarak gününü [dayStart] yapar. */
internal fun withDay(ms: Long, dayStart: Long): Long {
    val src = Calendar.getInstance().apply { timeInMillis = ms }
    return Calendar.getInstance().apply {
        timeInMillis = dayStart
        set(Calendar.HOUR_OF_DAY, src.get(Calendar.HOUR_OF_DAY)); set(Calendar.MINUTE, src.get(Calendar.MINUTE))
    }.timeInMillis
}
