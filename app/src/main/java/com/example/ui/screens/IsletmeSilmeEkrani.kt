package com.example.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.Branch
import com.example.ui.theme.*
import com.example.utils.IsletmeSilme
import com.example.utils.IsletmeSilme.Adim
import com.example.utils.UserAdminApi
import com.example.viewmodel.AppViewModel
import com.example.ui.components.okunurGenislik

/**
 * KVKK — "İşletmeyi ve tüm verisini sil" (BRANCH_DELETE_V2_ENABLED). Adımlar [IsletmeSilme] durum makinesinde:
 * 1) dışa aktarma önerisi 2) etki özeti 3) işletme kodunu birebir yazarak onay 4) silmeIsleri ilerlemesi.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IsletmeSilmeEkrani(viewModel: AppViewModel, branch: Branch, onBack: () -> Unit, onBitti: () -> Unit) {
    val context = LocalContext.current
    var d by remember(branch.id) { mutableStateOf(IsletmeSilme.baslat(branch.isletmeKodu, branch.ad)) }
    var mesgul by remember { mutableStateOf(false) }
    var bekleyenJson by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = !mesgul) { onBack() }

    val kaydet = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val json = bekleyenJson
        bekleyenJson = null
        if (uri != null && json != null) {
            runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } }
                .onSuccess { d = IsletmeSilme.disaAktarildi(d); Toast.makeText(context, "Veriler kaydedildi.", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, "Dosya yazılamadı.", Toast.LENGTH_LONG).show() }
        }
    }

    fun sil() {
        mesgul = true
        viewModel.deleteBranchData(branch.id, d.onayMetni.trim()) { r ->
            mesgul = false
            when (r) {
                is UserAdminApi.Basari -> if (r.result["bitti"] == true) d = IsletmeSilme.sunucudan(d, "bitti", d.sayilar, null)
                is UserAdminApi.Hata -> d = IsletmeSilme.cagriHatasi(d, r.mesaj)
                is UserAdminApi.VardiyaUyarisi -> d = IsletmeSilme.cagriHatasi(d, r.mesaj)
            }
        }
    }

    if (d.adim == Adim.OZET && d.ozet == null) {
        LaunchedEffect(branch.id) {
            viewModel.branchDeletionSummary(branch.id) { ozet, hata ->
                if (ozet != null) d = IsletmeSilme.ozetYuklendi(d, ozet) else d = d.copy(hata = hata)
            }
        }
    }
    if (d.adim == Adim.ILERLEME || d.adim == Adim.BITTI) {
        DisposableEffect(branch.id) {
            val reg = viewModel.listenDeletionJob(branch.id) { adim, sayilar, hata -> d = IsletmeSilme.sunucudan(d, adim, sayilar, hata) }
            onDispose { reg.remove() }
        }
    }

    Scaffold(
        containerColor = DarkBg,
        topBar = {
            TopAppBar(
                title = { Text("İşletmeyi ve tüm verisini sil", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !mesgul) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextPrimary) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        }
    ) { p ->
        Column(
            Modifier.fillMaxSize().padding(p).verticalScroll(rememberScrollState()).okunurGenislik().padding(16.dp).testTag("branch_delete_v2_${d.adim.name.lowercase()}"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Adım ${d.adim.ordinal + 1} / 4 · ${branch.ad}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            when (d.adim) {
                Adim.DISA_AKTAR -> {
                    Text(
                        "Silmeden önce sipariş, fiş ve vardiya kayıtlarını indirmeniz önerilir. Muhasebe ve yasal saklama yükümlülüğü işletmenizdedir; silinen veri geri getirilemez.",
                        color = TextPrimary, style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(
                        onClick = {
                            mesgul = true
                            viewModel.exportBranchJson(branch.id) { json, hata ->
                                mesgul = false
                                if (json != null) { bekleyenJson = json; kaydet.launch("${branch.isletmeKodu ?: branch.id}-veriler.json") }
                                else Toast.makeText(context, hata, Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = !mesgul,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("branch_export")
                    ) { Text(if (mesgul) "Hazırlanıyor…" else if (d.indirildi) "Yeniden indir" else "Önce verileri indir", color = BrandGoldLight, style = MaterialTheme.typography.labelLarge) }
                    if (d.indirildi) Text("✓ Veriler indirildi.", color = StatusGreenText, style = MaterialTheme.typography.bodySmall)
                }
                Adim.OZET -> {
                    val o = d.ozet
                    if (o == null) Text(d.hata ?: "Etki hesaplanıyor…", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    else {
                        Text(IsletmeSilme.ozetMetni(o), color = TextPrimary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("branch_delete_summary"))
                        o.filterValues { it > 0 }.forEach { (k, n) -> Text("$k: $n", color = TextSecondary, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                Adim.ONAY -> {
                    Text(
                        "Onaylamak için ${if (d.kod.isNotBlank()) "işletme kodunu" else "şube adını"} birebir yazın: \"${d.beklenenOnay}\"",
                        color = TextPrimary, style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = d.onayMetni,
                        onValueChange = { d = IsletmeSilme.onayYaz(d, it) },
                        label = { Text(if (d.kod.isNotBlank()) "İşletme kodu" else "Şube adı") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth().testTag("branch_delete_confirm_input")
                    )
                }
                Adim.ILERLEME, Adim.BITTI -> {
                    LinearProgressIndicator(progress = { d.ilerlemeOrani }, modifier = Modifier.fillMaxWidth().testTag("branch_delete_progress"), color = BrandGold, trackColor = DarkSurface)
                    Text(IsletmeSilme.ADIM_ETIKETI[d.sunucuAdim] ?: "Başlatılıyor…", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                    if (d.sayilar.isNotEmpty()) Text(d.sayilar.entries.joinToString(" · ") { "${it.key}: ${it.value}" }, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    if (d.adim == Adim.ILERLEME) Text("Ekrandan çıkabilirsiniz; silme sunucuda sürer.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
            d.hata?.takeIf { d.adim != Adim.OZET || d.ozet != null }?.let {
                Text(it, color = StatusRedText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.background(DarkSurface).padding(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (d.adim) {
                    Adim.DISA_AKTAR, Adim.OZET -> Button(
                        onClick = { d = IsletmeSilme.ileri(d) }, enabled = d.ileriGidebilir && !mesgul,
                        colors = dialogPrimaryButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("branch_delete_next")
                    ) { Text(if (d.adim == Adim.DISA_AKTAR && !d.indirildi) "İndirmeden devam et" else "Devam", style = MaterialTheme.typography.labelLarge) }
                    Adim.ONAY -> Button(
                        onClick = { d = IsletmeSilme.ileri(d); sil() }, enabled = d.onayGecerli && !mesgul,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusRed, contentColor = BrandOffWhite),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("branch_delete_confirm")
                    ) { Text("İşletmeyi ve tüm verisini sil", style = MaterialTheme.typography.labelLarge) }
                    Adim.ILERLEME -> if (d.hata != null) OutlinedButton(onClick = { sil() }, enabled = !mesgul, modifier = Modifier.heightIn(min = 48.dp).testTag("branch_delete_retry")) {
                        Text("Kaldığı yerden sürdür", color = BrandGoldLight, style = MaterialTheme.typography.labelLarge)
                    }
                    Adim.BITTI -> Button(onClick = onBitti, colors = dialogPrimaryButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("branch_delete_done")) {
                        Text("Kapat", style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (d.adim == Adim.OZET || d.adim == Adim.ONAY) {
                    TextButton(onClick = { d = IsletmeSilme.geri(d) }, enabled = !mesgul, modifier = Modifier.heightIn(min = 48.dp)) { Text("Geri", color = TextSecondary) }
                }
            }
        }
    }
}
