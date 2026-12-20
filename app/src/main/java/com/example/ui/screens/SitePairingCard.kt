package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.data.Branch
import com.example.ui.theme.*
import com.example.utils.ErrorUtils
import com.example.utils.SitePairing
import com.example.utils.SitePairing.CodeState
import com.example.viewmodel.AppViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * B2 "Web sitesi" kartı (yalnız admin, [com.example.utils.FeatureFlags.SITE_PAIRING_ENABLED]).
 * Eşleştirme kodu YALNIZ bu bileşenin bellek durumunda tutulur (remember; ViewModel/kalıcı durum yok): diyalog
 * kapanınca ya da ekrandan çıkınca düşer ve bir daha gösterilemez.
 */
@Composable
fun SitePairingCard(viewModel: AppViewModel, branch: Branch) {
    val context = LocalContext.current
    var codeState by remember(branch.id) { mutableStateOf<CodeState>(CodeState.Idle) }
    var showRotate by remember { mutableStateOf(false) }
    var rotating by remember { mutableStateOf(false) }
    var showRelink by remember { mutableStateOf(false) }
    var pendingAkis by remember { mutableStateOf<String?>(null) }
    var savingAkis by remember { mutableStateOf(false) }
    var cardError by remember { mutableStateOf<String?>(null) }

    val requestCode = {
        codeState = CodeState.Loading
        viewModel.createPairingCode(branch.id) { r -> codeState = SitePairing.toState(r, SystemClock.elapsedRealtime()) }
    }
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("tr-TR")) }
    val status = SitePairing.siteStatus(
        branch.siteUrl, branch.sonEslesme?.toDate()?.time, branch.sonAnahtarYenileme?.toDate()?.time,
    ) { fmt.format(Date(it)) }

    SitePairingCardContent(
        status = status,
        akis = SitePairing.normalizeAkis(branch.siparisAkisi),
        busy = rotating || savingAkis || codeState == CodeState.Loading,
        error = cardError,
        onPair = { cardError = null; requestCode() },
        onRotate = { cardError = null; showRotate = true },
        onAkisSelected = { to -> if (to != SitePairing.normalizeAkis(branch.siparisAkisi)) pendingAkis = to },
    )

    if (codeState != CodeState.Idle) {
        PairingCodeDialog(
            state = codeState,
            onNewCode = requestCode,
            onCopy = { kod -> copySensitive(context, kod) },
            onDismiss = { codeState = CodeState.Idle },
        )
    }
    if (showRotate) {
        RotateSiteKeyDialog(
            onConfirm = { hemen ->
                showRotate = false
                rotating = true
                viewModel.rotateSiteKey(branch.id, hemen) { r ->
                    rotating = false
                    when (r) {
                        is SitePairing.RotateResult.Success -> showRelink = true
                        is SitePairing.RotateResult.Error -> cardError = r.message
                    }
                }
            },
            onDismiss = { showRotate = false },
        )
    }
    if (showRelink) {
        ConfirmActionDialog(
            title = "Siteyi yeniden bağlayın",
            message = SitePairing.MSG_RELINK,
            confirmLabel = "Siteyi bağla",
            onConfirm = { showRelink = false; requestCode() },
            onDismiss = { showRelink = false },
            destructive = false,
            tagPrefix = "site_relink",
        )
    }
    pendingAkis?.let { to ->
        ConfirmActionDialog(
            title = SitePairing.akisLabel(to),
            message = SitePairing.akisConfirmMessage(to),
            confirmLabel = "Değiştir",
            onConfirm = {
                pendingAkis = null
                savingAkis = true
                viewModel.setSiparisAkisi(branch.id, to,
                    onSuccess = { savingAkis = false; Toast.makeText(context, SitePairing.akisLabel(to), Toast.LENGTH_SHORT).show() },
                    onError = { savingAkis = false; cardError = it })
            },
            onDismiss = { pendingAkis = null },
            destructive = false,
            tagPrefix = "site_akis",
        )
    }
}

/** Kod panoya: Android 13+ önizlemede gizlensin diye hassas işaretli. */
private fun copySensitive(context: Context, kod: String) {
    ErrorUtils.safeUiAction(context, "Kod kopyalanamadı") {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Eşleştirme kodu", kod)
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, "Kod kopyalandı", Toast.LENGTH_SHORT).show()
    }
}

/** Durumsuz kart gövdesi (ViewModel gerektirmez; dokunma hedefi testi bunu çizer). */
@Composable
fun SitePairingCardContent(
    status: SitePairing.SiteStatus,
    akis: String,
    busy: Boolean,
    error: String?,
    onPair: () -> Unit,
    onRotate: () -> Unit,
    onAkisSelected: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("site_pairing_card"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.5.dp, BorderColor.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Language, contentDescription = null, tint = BrandGoldLight, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Web sitesi", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                status.title,
                color = if (status.linked) TextPrimary else TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("site_status")
            )
            status.detail?.let { Text(it, color = TextSecondary, style = MaterialTheme.typography.bodySmall) }
            if (status.needsRelink) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(SitePairing.MSG_RELINK, color = BrandGoldLight, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onPair,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = DarkBg),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("site_pair_button")
                ) { Text("Siteyi bağla", style = MaterialTheme.typography.labelLarge) }
                OutlinedButton(
                    onClick = onRotate,
                    enabled = !busy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("site_rotate_button")
                ) { Text("Site anahtarını yenile", color = TextPrimary, style = MaterialTheme.typography.labelLarge) }
            }
            error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    it, color = StatusRedText, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("site_error")
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = BorderColor.copy(alpha = 0.35f), thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(12.dp))
            Text("Sipariş akışı", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading())
            Column(Modifier.selectableGroup()) {
                for (v in listOf(SitePairing.AKIS_WP, SitePairing.AKIS_UYGULAMA)) {
                    val sel = akis == v
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = sel, enabled = !busy, role = Role.RadioButton, onClick = { onAkisSelected(v) })
                            .testTag("site_akis_$v"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = sel, onClick = null, enabled = !busy)
                        Text(SitePairing.akisLabel(v), color = TextPrimary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            Text(SitePairing.akisDescription(akis), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Kod diyaloğu: büyük gruplu kod, kopyala, 15 dk sayaç (dakikada bir duyuru), süre dolunca "Yeni kod al". */
@Composable
fun PairingCodeDialog(state: CodeState, onNewCode: () -> Unit, onCopy: (String) -> Unit, onDismiss: () -> Unit) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val effective = SitePairing.tick(state, now)
    LaunchedEffect(state) {
        while (state is CodeState.Shown) {
            now = SystemClock.elapsedRealtime()
            if (SitePairing.remainingSeconds(state.expiresAtMs, now) == 0) break
            delay(1000)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text("Siteyi bağla", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
        text = {
            Column {
                when (effective) {
                    is CodeState.Shown -> {
                        Text(
                            "Kodu WordPress eklentisinin \"Uygulamaya bağla\" alanına girin. Kod tek kullanımlıktır ve bu pencere kapanınca bir daha gösterilmez.",
                            color = TextSecondary, style = MaterialTheme.typography.bodyMedium
                        )
                        if (effective.alreadyLinked) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                SitePairing.MSG_ALREADY_LINKED + (effective.linkedSite?.let { "\nBağlı site: $it" } ?: ""),
                                color = BrandGoldLight, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("pairing_already_linked")
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth().background(DarkBg.copy(alpha = 0.7f), RoundedCornerShape(10.dp)).padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                SitePairing.groupCode(effective.kod),
                                color = BrandGoldLight, style = MaterialTheme.typography.headlineMedium,
                                modifier = Modifier.weight(1f).testTag("pairing_code")
                                    .clearAndSetSemantics { contentDescription = "Eşleştirme kodu: " + SitePairing.spokenCode(effective.kod) }
                            )
                            IconButton(onClick = { onCopy(effective.kod) }, modifier = Modifier.size(48.dp).testTag("pairing_copy")) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Kodu kopyala", tint = TealPrimary)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        val sec = SitePairing.remainingSeconds(effective.expiresAtMs, now)
                        val minuteText = SitePairing.minuteAnnouncement(sec)
                        Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = minuteText }.testTag("pairing_countdown")) {
                            Text(
                                "Kalan süre: ${SitePairing.countdownText(sec)}",
                                color = TextSecondary, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.clearAndSetSemantics { }
                            )
                        }
                    }
                    is CodeState.Expired -> Text(
                        "Kodun süresi doldu. Yeni kod alın; eski kod artık çalışmaz.",
                        color = TextSecondary, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("pairing_expired")
                    )
                    is CodeState.Error -> Text(
                        effective.message, color = StatusRedText, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("pairing_error")
                    )
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = BrandGold, strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Kod alınıyor…", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            if (effective is CodeState.Expired || effective is CodeState.Error) {
                Button(
                    onClick = onNewCode,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = DarkBg),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("pairing_new_code")
                ) { Text(if (effective is CodeState.Error) "Tekrar dene" else "Yeni kod al", style = MaterialTheme.typography.labelLarge) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp).testTag("pairing_close")) {
                Text("Kapat", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

/** İki seçenekli onay: 24 saat geçişli (varsayılan) / hemen kopar. */
@Composable
fun RotateSiteKeyDialog(onConfirm: (hemen: Boolean) -> Unit, onDismiss: () -> Unit) {
    var hemen by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text("Site anahtarını yenile", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
        text = {
            Column(Modifier.selectableGroup()) {
                Text(
                    "Yeni anahtar uygulamada gösterilmez; site, yeni eşleştirme koduyla yeniden bağlanır.",
                    color = TextSecondary, style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                RotateOption(
                    selected = !hemen, label = "24 saat geçişli (önerilen)",
                    detail = "Eski site 24 saat daha çalışır; bu sürede siteyi yeniden bağlayın.",
                    tag = "rotate_option_24s", onClick = { hemen = false }
                )
                RotateOption(
                    selected = hemen, label = "Hemen kopar (eski site anında durur)",
                    detail = "Çağrı, sipariş ve menü eşitlemesi yeniden bağlanana kadar çalışmaz. Anahtar sızdıysa bunu seçin.",
                    tag = "rotate_option_hemen", onClick = { hemen = true }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(hemen) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (hemen) StatusRed else BrandGold,
                    contentColor = if (hemen) BrandOffWhite else DarkBg
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("rotate_confirm")
            ) { Text(if (hemen) "Hemen kopar" else "Yenile", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp).testTag("rotate_cancel")) {
                Text("Vazgeç", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@Composable
private fun RotateOption(selected: Boolean, label: String, detail: String, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
            Text(detail, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}
