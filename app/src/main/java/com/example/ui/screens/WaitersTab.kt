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

// --- TAB 3: WAITERS (Manager) ---
@Composable
fun WaitersTab(viewModel: AppViewModel) {
    val waiters by viewModel.waiters.collectAsStateWithLifecycle()
    val branchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var waiterToDelete by remember { mutableStateOf<User?>(null) }

    var waiterAd by remember { mutableStateOf("") }
    var waiterUsername by remember { mutableStateOf("") }
    var waiterSifre by remember { mutableStateOf("") }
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
            if (waiters.isEmpty()) {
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
                        fontSize = 16.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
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
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                    Text(
                                        text = waiter.kullaniciAdi,
                                        color = TextSecondary,
                                        fontSize = 13.sp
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
                                    Icon(Icons.Default.Delete, contentDescription = "Sil", tint = StatusRed)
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
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "${targetWaiter?.ad?.ifEmpty { targetWaiter.kullaniciAdi }} silinsin mi? Bu işlem geri alınamaz.",
                    color = TextSecondary,
                    fontSize = 14.sp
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
                        contentColor = StatusRed
                    ),
                    border = BorderStroke(1.dp, StatusRed),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("confirm_delete_waiter_button")
                ) {
                    Text("Sil", fontWeight = FontWeight.Bold)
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
            title = { Text("Garson Ekle", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = waiterAd,
                        onValueChange = { waiterAd = it },
                        label = { Text("Garson Adı") },
                        singleLine = true,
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
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealPrimary,
                            focusedLabelColor = TealPrimary,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("dialog_waiter_username_input")
                    )
                    OutlinedTextField(
                        value = waiterSifre,
                        onValueChange = { waiterSifre = it },
                        label = { Text("Şifre") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealPrimary,
                            focusedLabelColor = TealPrimary,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f)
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
                                    rol = "garson",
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
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover, contentColor = BrandOffWhite),
                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f))
                ) {
                    Text("Oluştur", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    ErrorUtils.safeUiAction(context) {
                        showAddDialog = false
                    }
                }) {
                    Text("İptal", color = TextSecondary)
                }
            }
        )
    }
}

// --- 5.5 PERSONEL (STAFF) TAB & SHIFT HISTORY ---
