package com.example.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Branch
import com.example.data.User
import com.example.ui.theme.*
import com.example.utils.FeatureFlags
import com.example.utils.IsletmeKodu
import com.example.utils.KullaniciOlayi
import com.example.utils.Roles
import com.example.utils.ShiftDateTimeUtils
import com.example.utils.SonGiris
import com.example.utils.TopluSecim
import com.example.utils.UserAdminApi
import com.example.viewmodel.AppViewModel

/** Admin turu — kullanıcı yönetimi ortak UI parçaları. */

/** Şifreyi panoya koyar; Android 13+ önizlemede gizlensin diye "hassas" işaretlenir. Şifre loglanmaz. */
internal fun sifreyiKopyala(context: Context, sifre: String) {
    val clip = ClipData.newPlainText("Şifre", sifre)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
    Toast.makeText(context, "Şifre kopyalandı.", Toast.LENGTH_SHORT).show()
}

/** "Güçlü şifre oluştur": iki alanı aynı rastgele şifreyle doldurur (çağıran görünür yapar). */
@Composable
internal fun SifreUretDugmesi(onUret: () -> Unit, tag: String) {
    OutlinedButton(onClick = onUret, modifier = Modifier.heightIn(min = 48.dp).testTag(tag)) {
        Text("Güçlü şifre oluştur", style = MaterialTheme.typography.labelLarge, color = BrandGoldLight)
    }
}

/** Şifre yalnız bu pencerede, bir kez gösterilir; kapatınca çağıran durumu tüketir (TekSeferlikSifre.tuket). */
@Composable
internal fun SifreBirKezDialog(hesap: String, sifre: String, onKapat: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = {},
        containerColor = DarkSurface,
        title = { Text("Şifre belirlendi", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "$hesap hesabının şifresi aşağıda. Bu pencere kapanınca bir daha gösterilmez; şimdi kopyalayıp kişiye iletin.",
                    color = TextSecondary, style = MaterialTheme.typography.bodyMedium
                )
                SelectionContainer {
                    Text(
                        sifre, color = TextPrimary, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth().background(DarkBg, RoundedCornerShape(8.dp)).padding(12.dp).testTag("one_time_password_text")
                    )
                }
                OutlinedButton(onClick = { sifreyiKopyala(context, sifre) }, modifier = Modifier.heightIn(min = 48.dp).testTag("one_time_password_copy")) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, tint = BrandGoldLight)
                    Spacer(Modifier.width(8.dp))
                    Text("Kopyala", style = MaterialTheme.typography.labelLarge, color = BrandGoldLight)
                }
            }
        },
        confirmButton = {
            Button(onClick = onKapat, colors = dialogPrimaryButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("one_time_password_close")) {
                Text("Kapat", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

/** 8. Anlık arama alanı (yerel süzme; ağ yok). */
@Composable
internal fun KullaniciAramaAlani(sorgu: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = sorgu,
        onValueChange = onChange,
        label = { Text("Ad, kullanıcı adı veya kod ara") },
        singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
        trailingIcon = {
            if (sorgu.isNotEmpty()) {
                IconButton(onClick = { onChange("") }, modifier = Modifier.testTag("user_search_clear")) {
                    Icon(Icons.Default.Close, contentDescription = "Aramayı temizle", tint = TextSecondary)
                }
            }
        },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Search),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = BrandGold,
            focusedLabelColor = BrandGoldLight,
            unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f)
        ),
        modifier = modifier.fillMaxWidth().testTag("user_search_input")
    )
}

/** 9. Toplu seçim çubuğu: "Seç" → seçim modu; "Tümü", "Pasife al (n)", "Vazgeç". */
@Composable
internal fun TopluSecimCubugu(secimModu: Boolean, adet: Int, onSecimModu: (Boolean) -> Unit, onTumu: () -> Unit, onPasif: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().testTag("bulk_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!secimModu) {
            TextButton(onClick = { onSecimModu(true) }, modifier = Modifier.heightIn(min = 48.dp).testTag("bulk_select_mode")) {
                Text("Çoklu seç", color = BrandGoldLight, style = MaterialTheme.typography.labelLarge)
            }
        } else {
            TextButton(onClick = onTumu, modifier = Modifier.heightIn(min = 48.dp).testTag("bulk_select_all")) {
                Text("Tümü", color = BrandGoldLight, style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = onPasif,
                enabled = adet > 0,
                colors = dialogPrimaryButtonColors(),
                modifier = Modifier.heightIn(min = 48.dp).testTag("bulk_deactivate")
            ) { Text("Pasife al ($adet)", style = MaterialTheme.typography.labelLarge) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { onSecimModu(false) }, modifier = Modifier.heightIn(min = 48.dp).testTag("bulk_cancel")) {
                Text("Vazgeç", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** 6. Kart satırları: "şu an vardiyada" rozeti (mevcut veri) + son giriş (bayrak). */
@Composable
internal fun KullaniciDurumSatiri(vardiyada: Boolean, sonGirisMs: Long?, sonGirisYuklendi: Boolean, nowMs: Long, tag: String) {
    if (!vardiyada && !sonGirisYuklendi) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 4.dp).testTag(tag)
    ) {
        if (vardiyada) {
            Text(
                "şu an vardiyada", color = StatusGreenText, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.background(StatusGreen.copy(alpha = 0.15f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        if (sonGirisYuklendi) {
            Text(SonGiris.metin(sonGirisMs, nowMs), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** 4. Tam silme: kullanıcı adı yazılmadan onay düğmesi açılmaz (sunucu da doğrular). */
@Composable
internal fun TamSilmeDialog(user: User, viewModel: AppViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var yazilan by remember { mutableStateOf("") }
    var calisiyor by remember { mutableStateOf(false) }
    val eslesiyor = yazilan.trim().lowercase() == user.kullaniciAdi.trim().lowercase() && user.kullaniciAdi.isNotBlank()
    AlertDialog(
        onDismissRequest = { if (!calisiyor) onDismiss() },
        containerColor = DarkSurface,
        title = { Text("Hesabı tamamen sil", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${user.ad.ifBlank { user.kullaniciAdi }} hesabı ve girişi silinecek; açık vardiyası kapatılır. Geçmiş vardiya ve çağrı kayıtları kalır. Geri alınamaz.",
                    color = TextSecondary, style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = yazilan,
                    onValueChange = { yazilan = it },
                    label = { Text("Onay için \"${user.kullaniciAdi}\" yazın") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = StatusRed, focusedLabelColor = StatusRedText, unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth().testTag("full_delete_confirm_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    calisiyor = true
                    viewModel.deleteStaffUserFully(user.uid, yazilan.trim()) { r ->
                        calisiyor = false
                        when (r) {
                            is UserAdminApi.Basari -> { Toast.makeText(context, "Hesap silindi.", Toast.LENGTH_SHORT).show(); onDismiss() }
                            is UserAdminApi.VardiyaUyarisi -> Toast.makeText(context, r.mesaj, Toast.LENGTH_LONG).show()
                            is UserAdminApi.Hata -> Toast.makeText(context, r.mesaj, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                enabled = eslesiyor && !calisiyor,
                colors = ButtonDefaults.buttonColors(containerColor = StatusRed, contentColor = BrandOffWhite),
                modifier = Modifier.heightIn(min = 48.dp).testTag("full_delete_confirm")
            ) { Text(if (calisiyor) "Siliniyor…" else "Tamamen sil", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !calisiyor, modifier = Modifier.heightIn(min = 48.dp)) { Text("Vazgeç", color = TextSecondary) }
        }
    )
}

private class YonetOnay(val baslik: String, val mesaj: String, val etiket: String, val tag: String, val yikici: Boolean, val eylem: () -> Unit)

/**
 * 2/3/5/7: rol değiştir, şube taşı (yalnız admin), oturumları kapat, şifre belirle kısayolu ve son 20 olay.
 * Yetki sunucuda; burada yalnız yapılabilecekler gösterilir. USER_ADMIN_V2_ENABLED arkasında açılır.
 */
@Composable
internal fun KullaniciYonetDialog(
    user: User,
    viewModel: AppViewModel,
    isAdmin: Boolean,
    vardiyada: Boolean,
    onSifre: (() -> Unit)?,
    onSil: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val branches by viewModel.branches.collectAsStateWithLifecycle()
    val sonGirisler by viewModel.lastSignIns.collectAsStateWithLifecycle()
    val roller = if (isAdmin) Roles.ADMIN_CREATABLE else Roles.MANAGER_CREATABLE
    var rol by remember(user.uid) { mutableStateOf(user.rol) }
    var hedefSube by remember(user.uid) { mutableStateOf<String?>(null) }
    var calisiyor by remember { mutableStateOf(false) }
    var onay by remember { mutableStateOf<YonetOnay?>(null) }
    var olaylar by remember(user.uid) { mutableStateOf<List<KullaniciOlayi>?>(null) }
    var olayHata by remember(user.uid) { mutableStateOf<String?>(null) }
    var yenile by remember { mutableIntStateOf(0) }
    val now = remember { System.currentTimeMillis() }
    val ad = user.ad.ifBlank { user.kullaniciAdi }

    LaunchedEffect(user.uid, yenile) {
        viewModel.loadUserEvents(user.uid, user.branchId) { list, err -> olaylar = list; olayHata = err }
    }

    val sonuc: (String) -> (UserAdminApi.Sonuc) -> Unit = { basariMesaji ->
        { r ->
            calisiyor = false
            when (r) {
                is UserAdminApi.Basari -> { Toast.makeText(context, basariMesaji, Toast.LENGTH_SHORT).show(); yenile++ }
                is UserAdminApi.VardiyaUyarisi -> Toast.makeText(context, r.mesaj, Toast.LENGTH_LONG).show()
                is UserAdminApi.Hata -> Toast.makeText(context, r.mesaj, Toast.LENGTH_LONG).show()
            }
        }
    }
    fun rolKaydet(vardiyaOnay: Boolean) {
        calisiyor = true
        viewModel.changeStaffRole(user.uid, rol, vardiyaOnay) { r ->
            if (r is UserAdminApi.VardiyaUyarisi) {
                calisiyor = false
                onay = YonetOnay("Açık vardiya", r.mesaj + " Yine de rol değiştirilsin mi?", "Değiştir", "user_role_shift", false) { rolKaydet(true) }
            } else sonuc("Rol güncellendi.")(r)
        }
    }

    onay?.let { o ->
        ConfirmActionDialog(
            title = o.baslik, message = o.mesaj, confirmLabel = o.etiket, tagPrefix = o.tag, destructive = o.yikici,
            onConfirm = { onay = null; o.eylem() },
            onDismiss = { onay = null }
        )
    }

    AlertDialog(
        onDismissRequest = { if (!calisiyor) onDismiss() },
        containerColor = DarkSurface,
        title = { Text("$ad — Hesabı yönet", color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.screenHeading()) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("user_manage_dialog"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    listOfNotNull(
                        IsletmeKodu.kartEtiketi(user.kullaniciAdi, user.isletmeKodu),
                        if (user.uid in sonGirisler) SonGiris.metin(sonGirisler[user.uid], now) else null,
                        if (vardiyada) "şu an vardiyada" else null
                    ).joinToString(" · "),
                    color = TextSecondary, style = MaterialTheme.typography.bodySmall
                )

                Text("Rol", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                RoleSelector(roles = roller, selected = rol, onSelect = { rol = it })
                Button(
                    onClick = { rolKaydet(false) },
                    enabled = !calisiyor && rol != user.rol && rol in roller,
                    colors = dialogPrimaryButtonColors(),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("user_role_save")
                ) { Text("Rolü kaydet", style = MaterialTheme.typography.labelLarge) }

                if (isAdmin) {
                    HorizontalDivider(color = BorderColor.copy(alpha = 0.3f))
                    Text("Şube taşı", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                    if (vardiyada) Text("Açık vardiyası varken taşınamaz.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    BranchSecici(branches.filter { it.id != user.branchId }, hedefSube) { hedefSube = it }
                    Button(
                        onClick = {
                            val b = branches.firstOrNull { it.id == hedefSube } ?: return@Button
                            onay = YonetOnay(
                                "Şube taşı", "$ad \"${b.ad}\" şubesine taşınsın mı? İşletme kodu farklıysa giriş adı \"${IsletmeKodu.gosterim(user.kullaniciAdi, b.isletmeKodu)}\" olur.",
                                "Taşı", "user_move", false
                            ) { calisiyor = true; viewModel.moveStaffBranch(user.uid, b.id) { r -> sonuc("Kullanıcı taşındı.")(r); if (r is UserAdminApi.Basari) onDismiss() } }
                        },
                        enabled = !calisiyor && !vardiyada && hedefSube != null,
                        colors = dialogPrimaryButtonColors(),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("user_move_save")
                    ) { Text("Taşı", style = MaterialTheme.typography.labelLarge) }
                }

                HorizontalDivider(color = BorderColor.copy(alpha = 0.3f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onSifre != null) {
                        OutlinedButton(onClick = onSifre, enabled = !calisiyor, modifier = Modifier.heightIn(min = 48.dp).testTag("user_manage_password")) {
                            Text("Şifre belirle", style = MaterialTheme.typography.labelLarge, color = BrandGoldLight)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onay = YonetOnay("Oturumları kapat", "$ad tüm cihazlarda çıkışa düşürülsün mü? Yeniden giriş yapması gerekir.", "Kapat", "user_revoke", true) {
                                calisiyor = true; viewModel.revokeStaffSessions(user.uid, sonuc("Oturumlar kapatıldı."))
                            }
                        },
                        enabled = !calisiyor,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("user_revoke")
                    ) { Text("Oturumları kapat", style = MaterialTheme.typography.labelLarge, color = BrandGoldLight) }
                }
                OutlinedButton(onClick = onSil, enabled = !calisiyor, modifier = Modifier.heightIn(min = 48.dp).testTag("user_manage_delete")) {
                    Text("Hesabı tamamen sil", style = MaterialTheme.typography.labelLarge, color = StatusRedText)
                }
                // KVKK md. 11: kişinin verilerini paylaş menüsüyle ilet (exportStaffData).
                OutlinedButton(
                    onClick = {
                        calisiyor = true
                        viewModel.exportStaffJson(user.uid) { json, hata ->
                            calisiyor = false
                            if (json == null) { Toast.makeText(context, hata, Toast.LENGTH_LONG).show(); return@exportStaffJson }
                            val gonder = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(android.content.Intent.EXTRA_SUBJECT, "$ad — kişisel veriler")
                                putExtra(android.content.Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(android.content.Intent.createChooser(gonder, "Verilerini paylaş"))
                        }
                    },
                    enabled = !calisiyor,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("user_export_data")
                ) { Text("Verilerini indir", style = MaterialTheme.typography.labelLarge, color = BrandGoldLight) }

                HorizontalDivider(color = BorderColor.copy(alpha = 0.3f))
                Text("Son olaylar", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                when {
                    olayHata != null -> Text(olayHata!!, color = StatusRedText, style = MaterialTheme.typography.bodySmall)
                    olaylar == null -> Text("Yükleniyor…", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    olaylar!!.isEmpty() -> Text("Kayıtlı olay yok.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    else -> olaylar!!.forEach { o ->
                        Text(
                            listOfNotNull(o.zamanMs?.let { ShiftDateTimeUtils.formatShiftStart(it, now) }, o.metin()).joinToString(" · "),
                            color = TextSecondary, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("user_event_${o.id}")
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !calisiyor, modifier = Modifier.heightIn(min = 48.dp).testTag("user_manage_close")) {
                Text("Kapat", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun BranchSecici(secenekler: List<Branch>, secili: String?, onSec: (String) -> Unit) {
    Column(Modifier.selectableGroup()) {
        secenekler.forEach { b ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(selected = b.id == secili, onClick = { onSec(b.id) }, role = Role.RadioButton)
                    .testTag("user_move_branch_${b.id}")
            ) {
                RadioButton(selected = b.id == secili, onClick = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    listOfNotNull(b.ad, b.isletmeKodu?.takeIf { it.isNotBlank() }?.let { "kod: $it" }).joinToString(" · "),
                    color = TextPrimary, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
