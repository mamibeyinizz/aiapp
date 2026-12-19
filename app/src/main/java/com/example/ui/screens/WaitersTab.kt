package com.example.ui


import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel

// --- TAB 3: WAITERS (Manager) ---
@Composable
fun WaitersTab(viewModel: AppViewModel) {
    val waiters by viewModel.waiters.collectAsStateWithLifecycle()
    val branchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var waiterToDelete by remember { mutableStateOf<User?>(null) }

    var waiterAd by remember { mutableStateOf("") }
    var waiterRol by remember { mutableStateOf(com.example.utils.Roles.GARSON) }
    // Bayrak kapalıyken yalnızca garson (eski davranış); açıkken garson/mutfak/bar/komi. Müdür/admin seçilemez.
    val creatableRoles = com.example.utils.Roles.creatableRoles(
        com.example.utils.Roles.MUDUR, com.example.utils.FeatureFlags.USE_CLOUD_USER_CREATE
    ).filter { it != com.example.utils.Roles.MUDUR }
    var waiterUsername by remember { mutableStateOf("") }
    var waiterSifre by remember { mutableStateOf("") }
    var waiterSifreVisible by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DarkBg,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    ErrorUtils.safeUiAction(context) {
                        waiterAd = ""
                        waiterUsername = ""
                        waiterSifre = ""
                        showAddDialog = true
                    }
                },
                containerColor = BrandGreenHover,
                contentColor = BrandOffWhite,
                shape = CircleShape,
                modifier = Modifier
                    .testTag("add_waiter_fab")
                    .border(1.dp, BrandGold.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Garson Ekle", tint = BrandOffWhite)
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
            if (waiters.isEmpty() && !rosterLoaded) {
                Box(Modifier.fillMaxSize().testTag("waiters_loading"), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = BrandGold)
                }
            } else if (waiters.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.PeopleOutline,
                        contentDescription = null,
                        tint = TextSecondary.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Henüz garson eklenmemiş",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Sağ alttaki + düğmesiyle ekleyin.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(waiters, key = { it.uid }) { waiter ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("waiter_card_${waiter.uid}"),
                            colors = CardDefaults.cardColors(containerColor = DarkSurface),
                            border = BorderStroke(1.dp, BorderColor),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(BrandGreenHover, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Person, contentDescription = null, tint = BrandOffWhite)
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column {
                                    Text(
                                        text = waiter.ad,
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "@${waiter.kullaniciAdi}",
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        ErrorUtils.safeUiAction(context) {
                                            waiterToDelete = waiter
                                        }
                                    },
                                    modifier = Modifier.testTag("delete_waiter_button_${waiter.uid}")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "${waiter.ad.ifEmpty { waiter.kullaniciAdi }} kullanıcısını sil", tint = StatusRedText)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (waiterToDelete != null) {
        val targetWaiter = waiterToDelete
        AlertDialog(
            onDismissRequest = { waiterToDelete = null },
            containerColor = DarkSurface,
            title = {
                Text(
                    text = "Garsonu Sil",
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = "${targetWaiter?.ad?.ifEmpty { targetWaiter.kullaniciAdi }} silinsin mi? Bu işlem geri alınamaz.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        ErrorUtils.safeUiAction(context, "Garson silinirken hata oluştu") {
                            val uidToDelete = targetWaiter?.uid ?: ""
                            waiterToDelete = null
                            if (uidToDelete.isNotEmpty()) {
                                viewModel.deleteUser(
                                    uid = uidToDelete,
                                    onSuccess = {
                                        Toast.makeText(context, "Garson silindi.", Toast.LENGTH_SHORT).show()
                                    },
                                    onError = { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                )
                            }
                        }
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = StatusRedText
                    ),
                    border = BorderStroke(1.dp, StatusRed),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("confirm_delete_waiter_button")
                ) {
                    Text("Sil", style = MaterialTheme.typography.titleMedium)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        ErrorUtils.safeUiAction(context) {
                            waiterToDelete = null
                        }
                    },
                    modifier = Modifier.testTag("cancel_delete_waiter_button")
                ) {
                    Text("İptal", color = TextSecondary)
                }
            }
        )
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = DarkSurface,
            title = { Text("Garson Ekle", color = TextPrimary, style = MaterialTheme.typography.titleMedium) },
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
                                    rol = waiterRol.takeIf { it in creatableRoles } ?: com.example.utils.Roles.GARSON,
                                    onSuccess = {
                                        showAddDialog = false
                                        Toast.makeText(context, "Garson başarıyla oluşturuldu.", Toast.LENGTH_SHORT).show()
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

// --- 5.5 PERSONEL (STAFF) TAB & SHIFT HISTORY ---
