package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Branch
import com.example.ui.theme.*
import com.example.utils.ErrorUtils
import com.example.utils.FeatureFlags
import com.example.utils.IsletmeKodu
import com.example.utils.KurulumSihirbazi
import com.example.utils.KurulumSihirbazi.Adim
import com.example.utils.Roles
import com.example.viewmodel.AppViewModel
import kotlinx.coroutines.delay

/** Kod alanının anlık durumu (benzersizlik isletmeKodlari/{kod} okunarak denetlenir). */
sealed interface KodDurumu {
    data object Bos : KodDurumu
    data class Gecersiz(val mesaj: String) : KodDurumu
    data object Kontrol : KodDurumu
    data object Musait : KodDurumu
    data object Alinmis : KodDurumu
    data object Okunamadi : KodDurumu
}

internal fun kodDurumuMetni(d: KodDurumu): String? = when (d) {
    KodDurumu.Bos -> null
    is KodDurumu.Gecersiz -> d.mesaj
    KodDurumu.Kontrol -> "Kod denetleniyor…"
    KodDurumu.Musait -> "Kod kullanılabilir."
    KodDurumu.Alinmis -> "Bu kod alınmış; başka bir kod seçin."
    KodDurumu.Okunamadi -> "Kod denetlenemedi; bağlantıyı kontrol edin."
}

/** Kod girdisini anlık denetler (400 ms bekleyip tek okuma). */
@Composable
private fun rememberKodDurumu(viewModel: AppViewModel, kod: String): KodDurumu {
    var durum by remember { mutableStateOf<KodDurumu>(KodDurumu.Bos) }
    LaunchedEffect(kod) {
        if (kod.isEmpty()) { durum = KodDurumu.Bos; return@LaunchedEffect }
        val hata = IsletmeKodu.dogrula(kod)
        if (hata != null) { durum = KodDurumu.Gecersiz(hata.mesaj); return@LaunchedEffect }
        durum = KodDurumu.Kontrol
        delay(400)
        viewModel.checkBusinessCodeAvailable(kod) { ok ->
            durum = when (ok) { true -> KodDurumu.Musait; false -> KodDurumu.Alinmis; null -> KodDurumu.Okunamadi }
        }
    }
    return durum
}

private fun kodGirdisi(raw: String): String = raw.lowercase().filterNot { it.isWhitespace() }.take(IsletmeKodu.MAX_UZUNLUK)

private fun copySensitive(context: Context, label: String, value: String) {
    ErrorUtils.safeUiAction(context, "Kopyalanamadı") {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, value)
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, "$label kopyalandı", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = BrandGold,
    focusedLabelColor = BrandGoldLight,
    unfocusedBorderColor = BorderColor.copy(alpha = 0.5f)
)

// ───────────────────────── Şube ekranı: İşletme kodu kartı ─────────────────────────

/** Faz D şube düzenleme: kod yoksa atanabilir (bir kez), varsa salt okunur. Yalnız admin, [FeatureFlags.ISLETME_KODU_ENABLED]. */
@Composable
fun BusinessCodeCard(viewModel: AppViewModel, branch: Branch) {
    val context = LocalContext.current
    var input by remember(branch.id) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val durum = rememberKodDurumu(viewModel, input)
    LaunchedEffect(branch.id, branch.isletmeKodu) {
        if (branch.isletmeKodu.isNullOrBlank() && input.isEmpty()) viewModel.suggestBusinessCode(branch.ad) { s -> if (input.isEmpty() && s != null) input = s }
    }
    BusinessCodeCardContent(
        kod = branch.isletmeKodu,
        input = input,
        onInput = { input = kodGirdisi(it); error = null },
        durum = durum,
        busy = busy,
        error = error,
        onAssign = { confirm = true }
    )
    if (confirm) {
        ConfirmActionDialog(
            title = "İşletme kodu atansın mı?",
            message = "\"$input\" bu şubenin kalıcı kodu olacak ve DEĞİŞTİRİLEMEYECEK. Yeni kullanıcılar \"ad @$input\" biçiminde giriş yapar; mevcut kullanıcılar eskisi gibi girer.",
            confirmLabel = "Kodu ata",
            destructive = false,
            tagPrefix = "business_code_confirm",
            onDismiss = { confirm = false },
            onConfirm = {
                confirm = false
                busy = true
                viewModel.assignBusinessCode(branch.id, input,
                    onSuccess = { busy = false; Toast.makeText(context, "İşletme kodu atandı.", Toast.LENGTH_SHORT).show() },
                    onError = { busy = false; error = it })
            }
        )
    }
}

/** Durumsuz kart gövdesi (dokunma hedefi testi bunu çizer). */
@Composable
internal fun BusinessCodeCardContent(
    kod: String?,
    input: String,
    onInput: (String) -> Unit,
    durum: KodDurumu,
    busy: Boolean,
    error: String?,
    onAssign: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("business_code_card"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.5.dp, BorderColor.copy(alpha = 0.35f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("İşletme kodu", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            if (!kod.isNullOrBlank()) {
                Text(kod, color = BrandGoldLight, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("business_code_value"))
                Text(
                    "Personel \"ad @$kod\" biçiminde giriş yapar. Kod değiştirilemez.",
                    color = TextSecondary, style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    "Bu şubenin işletme kodu yok: yeni kullanıcılar tüm müşterilerle ortak (eski) ad alanında açılır. Bu şubeye işletme kodu verin.",
                    color = StatusRedText, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("business_code_missing")
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = onInput,
                    label = { Text("İşletme kodu") },
                    supportingText = { Text(kodDurumuMetni(durum) ?: "3-20 karakter: küçük harf, rakam, tire.") },
                    isError = durum is KodDurumu.Gecersiz || durum == KodDurumu.Alinmis,
                    singleLine = true,
                    enabled = !busy,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("business_code_input")
                )
                Button(
                    onClick = onAssign,
                    enabled = !busy && durum == KodDurumu.Musait,
                    colors = dialogPrimaryButtonColors(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("business_code_assign")
                ) { Text(if (busy) "Atanıyor…" else "Kodu ata", style = MaterialTheme.typography.labelLarge) }
            }
            if (error != null) {
                Text(error, color = StatusRedText, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("business_code_error"))
            }
        }
    }
}

// ───────────────────────── Yeni işletme sihirbazı ─────────────────────────

/**
 * Admin "Yeni işletme" sihirbazı ([FeatureFlags.ONBOARDING_WIZARD_ENABLED] + [FeatureFlags.ISLETME_KODU_ENABLED]).
 * [baslangic] null → yeni işletme; dolu → yarıda kalan kurulum (KurulumSihirbazi.devam) kaldığı adımdan.
 */
@Composable
fun OnboardingWizardDialog(viewModel: AppViewModel, baslangic: KurulumSihirbazi.Durum?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val branches by viewModel.branches.collectAsStateWithLifecycle()
    var durum by remember { mutableStateOf(baslangic ?: KurulumSihirbazi.Durum()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val branch = branches.firstOrNull { it.id == durum.branchId }

    // Adım 1 girdileri
    var subeAdi by remember { mutableStateOf("") }
    var kod by remember { mutableStateOf("") }
    var kodElle by remember { mutableStateOf(false) }
    // Adım 2 girdileri — şifre YALNIZ bu adımın bellek durumunda; adım geçince düşer.
    var mudurAd by remember { mutableStateOf("") }
    var mudurKullanici by remember { mutableStateOf("") }
    var mudurSifre by remember(durum.adim) { mutableStateOf(if (durum.adim == Adim.MUDUR) KurulumSihirbazi.sifreUret() else "") }
    var mudurEtiketi by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(subeAdi) {
        if (durum.adim != Adim.SUBE || kodElle || subeAdi.isBlank()) return@LaunchedEffect
        delay(500)
        viewModel.suggestBusinessCode(subeAdi) { s -> if (!kodElle && s != null) kod = s }
    }
    val kodDurumu = rememberKodDurumu(viewModel, if (durum.adim == Adim.SUBE) kod else "")

    Dialog(onDismissRequest = { if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = DarkBg, modifier = Modifier.fillMaxSize().testTag("onboarding_wizard")) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                WizardHeader(durum.adim, enabled = !busy, onClose = onDismiss)
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (durum.adim) {
                        Adim.SUBE -> WizardSubeStep(
                            ad = subeAdi, onAd = { subeAdi = it; error = null },
                            kod = kod, onKod = { kod = kodGirdisi(it); kodElle = true; error = null },
                            kodDurumu = kodDurumu
                        )
                        Adim.MUDUR -> WizardMudurStep(
                            kod = branch?.isletmeKodu.orEmpty(),
                            ad = mudurAd, onAd = { mudurAd = it; error = null },
                            kullaniciAdi = mudurKullanici, onKullaniciAdi = { mudurKullanici = it.lowercase().trim(); error = null },
                            sifre = mudurSifre, onSifre = { mudurSifre = it; error = null },
                            onCopy = { copySensitive(context, "Şifre", mudurSifre) }
                        )
                        Adim.OZET -> {
                            WizardOzetStep(branch?.ad.orEmpty(), branch?.isletmeKodu.orEmpty(), mudurEtiketi)
                            if (FeatureFlags.SITE_PAIRING_ENABLED && branch != null) SitePairingCard(viewModel, branch)
                        }
                        Adim.KONTROL -> WizardKontrolStep()
                    }
                    if (error != null) {
                        Text(error!!, color = StatusRedText, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("wizard_error"))
                    }
                }
                WizardFooter(
                    adim = durum.adim,
                    busy = busy,
                    primaryEnabled = when (durum.adim) {
                        Adim.SUBE -> kodDurumu == KodDurumu.Musait && subeAdi.isNotBlank()
                        Adim.MUDUR -> branch != null
                        else -> true
                    },
                    onBack = KurulumSihirbazi.geri(durum)?.let { g -> { durum = g } },
                    onPrimary = {
                        error = null
                        when (durum.adim) {
                            Adim.SUBE -> {
                                KurulumSihirbazi.subeHatasi(subeAdi, kod)?.let { error = it; return@WizardFooter }
                                busy = true
                                viewModel.createBranchWithCode(subeAdi, kod,
                                    onSuccess = { id -> busy = false; durum = KurulumSihirbazi.subeOlustu(durum, id) },
                                    onError = { busy = false; error = it })
                            }
                            Adim.MUDUR -> {
                                val b = branch ?: return@WizardFooter
                                KurulumSihirbazi.mudurHatasi(mudurAd, mudurKullanici, mudurSifre)?.let { error = it; return@WizardFooter }
                                busy = true
                                viewModel.addUser(b.id, mudurAd.trim(), mudurKullanici, mudurSifre, Roles.MUDUR,
                                    onSuccess = {
                                        busy = false
                                        mudurEtiketi = IsletmeKodu.gosterim(mudurKullanici.trim().lowercase(), b.isletmeKodu)
                                        durum = KurulumSihirbazi.mudurOlustu(durum)
                                    },
                                    onError = { busy = false; error = it })
                            }
                            Adim.OZET -> KurulumSihirbazi.ileri(durum)?.let { durum = it }
                            Adim.KONTROL -> onDismiss()
                        }
                    }
                )
            }
        }
    }
}

@Composable
internal fun WizardHeader(adim: Adim, enabled: Boolean, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Yeni işletme", color = TextPrimary, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.screenHeading())
            Text("Adım ${adim.no}/${KurulumSihirbazi.ADIM_SAYISI}: ${adim.baslik}", color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("wizard_step"))
        }
        IconButton(onClick = onClose, enabled = enabled, modifier = Modifier.size(48.dp).testTag("wizard_close")) {
            Icon(Icons.Default.Close, contentDescription = "Sihirbazı kapat (kaldığı yerden sürdürülebilir)", tint = TextSecondary)
        }
    }
}

@Composable
internal fun WizardFooter(adim: Adim, busy: Boolean, primaryEnabled: Boolean, onBack: (() -> Unit)?, onPrimary: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onBack != null) {
            OutlinedButton(onClick = onBack, enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wizard_back")) {
                Text("Geri", style = MaterialTheme.typography.labelLarge)
            }
        }
        val label = when (adim) {
            Adim.SUBE -> "Şubeyi oluştur"
            Adim.MUDUR -> "Müdürü oluştur"
            Adim.OZET -> "Devam"
            Adim.KONTROL -> "Bitir"
        }
        Button(
            onClick = onPrimary,
            enabled = !busy && primaryEnabled,
            colors = dialogPrimaryButtonColors(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wizard_primary")
        ) { Text(if (busy) "Kaydediliyor…" else label, style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
internal fun WizardSubeStep(ad: String, onAd: (String) -> Unit, kod: String, onKod: (String) -> Unit, kodDurumu: KodDurumu) {
    Text("Şube adını yazın; işletme kodu addan önerilir, değiştirebilirsiniz. Kod sonradan DEĞİŞTİRİLEMEZ.",
        color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(
        value = ad, onValueChange = onAd, label = { Text("Şube adı") }, singleLine = true,
        colors = fieldColors(), modifier = Modifier.fillMaxWidth().testTag("wizard_branch_name")
    )
    OutlinedTextField(
        value = kod, onValueChange = onKod, label = { Text("İşletme kodu") }, singleLine = true,
        supportingText = { Text(kodDurumuMetni(kodDurumu) ?: "3-20 karakter: küçük harf, rakam, tire.") },
        isError = kodDurumu is KodDurumu.Gecersiz || kodDurumu == KodDurumu.Alinmis,
        colors = fieldColors(), modifier = Modifier.fillMaxWidth().testTag("wizard_business_code")
    )
}

@Composable
internal fun WizardMudurStep(
    kod: String,
    ad: String, onAd: (String) -> Unit,
    kullaniciAdi: String, onKullaniciAdi: (String) -> Unit,
    sifre: String, onSifre: (String) -> Unit,
    onCopy: () -> Unit,
) {
    Text("İlk müdür hesabı. Şifre YALNIZ burada gösterilir; oluşturmadan önce kopyalayıp müdüre iletin.",
        color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(value = ad, onValueChange = onAd, label = { Text("Müdürün adı") }, singleLine = true,
        colors = fieldColors(), modifier = Modifier.fillMaxWidth().testTag("wizard_manager_name"))
    OutlinedTextField(
        value = kullaniciAdi, onValueChange = onKullaniciAdi, label = { Text("Kullanıcı adı") }, singleLine = true,
        supportingText = { Text(if (kullaniciAdi.isBlank()) com.example.utils.CredentialRules.USERNAME_HINT else "Giriş: ${IsletmeKodu.gosterim(kullaniciAdi, kod)}") },
        colors = fieldColors(), modifier = Modifier.fillMaxWidth().testTag("wizard_manager_username")
    )
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = sifre, onValueChange = onSifre, label = { Text("Şifre") }, singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            Row {
                IconButton(onClick = { visible = !visible }, modifier = Modifier.size(48.dp).testTag("wizard_toggle_password")) {
                    Icon(if (visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (visible) "Şifreyi gizle" else "Şifreyi göster", tint = TextSecondary)
                }
                IconButton(onClick = onCopy, modifier = Modifier.size(48.dp).testTag("wizard_copy_password")) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Şifreyi kopyala", tint = BrandGoldLight)
                }
            }
        },
        colors = fieldColors(), modifier = Modifier.fillMaxWidth().testTag("wizard_manager_password")
    )
}

@Composable
internal fun WizardOzetStep(subeAdi: String, kod: String, mudurEtiketi: String?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface), shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("wizard_summary")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(subeAdi, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            Text("İşletme kodu: $kod", color = BrandGoldLight, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (mudurEtiketi != null) "Müdür girişi: $mudurEtiketi (şifre önceki adımda gösterildi)"
                else "Müdür hesabı oluşturuldu. Şifre yeniden gösterilmez; gerekirse şube ekranından güncelleyin.",
                color = TextSecondary, style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
internal fun WizardKontrolStep() {
    Text("Kuruluma başlamadan önce:", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
    KurulumSihirbazi.KONTROL_LISTESI.forEachIndexed { i, madde ->
        Row(Modifier.fillMaxWidth().background(DarkSurface, RoundedCornerShape(10.dp)).padding(12.dp)) {
            Text("${i + 1}. ", color = BrandGoldLight, style = MaterialTheme.typography.bodyMedium)
            Text(madde, color = TextPrimary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("wizard_check_$i"))
        }
    }
}
