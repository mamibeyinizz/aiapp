package com.example.ui

import com.example.ui.selectedChip
import android.content.Context
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*
import com.example.utils.BatteryOptimization
import com.example.utils.ErrorUtils
import com.example.utils.SoundSettingsManager
import com.example.ui.components.okunurGenislik

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Ayarlardan çıkınca önizleme sesi susar.
    DisposableEffect(Unit) { onDispose { SoundSettingsManager.stopActiveSound() } }

    var garsonSound by remember { mutableStateOf(SoundSettingsManager.getSoundForCallType(context, "garson")) }
    var hesapSound by remember { mutableStateOf(SoundSettingsManager.getSoundForCallType(context, "hesap")) }
    var siparisSound by remember { mutableStateOf(SoundSettingsManager.getSoundForCallType(context, "siparis")) }

    var volume by remember { mutableFloatStateOf(SoundSettingsManager.getVolume(context).toFloat()) }
    var vibrationEnabled by remember { mutableStateOf(SoundSettingsManager.isVibrationEnabled(context)) }
    var playInSilentMode by remember { mutableStateOf(SoundSettingsManager.isPlayInSilentMode(context)) }
    var ticketAlerts by remember { mutableStateOf(SoundSettingsManager.isTicketAlertsEnabled(context)) }

    var batteryIgnoring by remember { mutableStateOf(BatteryOptimization.isIgnoring(context)) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                batteryIgnoring = BatteryOptimization.isIgnoring(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        modifier = modifier.background(DarkBg),
        containerColor = DarkBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Bildirim ve Ses Ayarları",
                        style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(),
                        color = TextPrimary
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            ErrorUtils.safeUiAction(context) {
                                onBackClick()
                            }
                        },
                        modifier = Modifier.size(48.dp).testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Geri",
                            tint = TealPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .okunurGenislik()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Section Header: Call Sounds
            Text(
                text = "ÇAĞRI TİPİNE GÖRE BİLDİRİM SESLERİ",
                style = MaterialTheme.typography.labelMedium,
                color = TealAccent
            )

            // Garson Call Sound Card
            CallTypeSoundCard(
                title = "Garson Çağrısı Sesi",
                description = "Masa garson çağırdığında çalacak ses",
                icon = Icons.Default.Person,
                selectedSoundId = garsonSound,
                volume = volume.toInt(),
                testTagPrefix = "garson",
                onSoundSelected = { soundId ->
                    ErrorUtils.safeUiAction(context) {
                        garsonSound = soundId
                        SoundSettingsManager.setSoundForCallType(context, "garson", soundId)
                    }
                }
            )

            // Hesap Call Sound Card
            CallTypeSoundCard(
                title = "Hesap İsteği Sesi",
                description = "Masa hesap istediğinde çalacak ses",
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                selectedSoundId = hesapSound,
                volume = volume.toInt(),
                testTagPrefix = "hesap",
                onSoundSelected = { soundId ->
                    ErrorUtils.safeUiAction(context) {
                        hesapSound = soundId
                        SoundSettingsManager.setSoundForCallType(context, "hesap", soundId)
                    }
                }
            )

            // Siparis Call Sound Card
            CallTypeSoundCard(
                title = "Sipariş Sesi",
                description = "Yeni sipariş verildiğinde çalacak ses",
                icon = Icons.Default.ShoppingBag,
                selectedSoundId = siparisSound,
                volume = volume.toInt(),
                testTagPrefix = "siparis",
                onSoundSelected = { soundId ->
                    ErrorUtils.safeUiAction(context) {
                        siparisSound = soundId
                        SoundSettingsManager.setSoundForCallType(context, "siparis", soundId)
                    }
                }
            )

            // Section Header: Volume & Vibration
            Text(
                text = "SES SEVİYESİ VE TİTREŞİM",
                style = MaterialTheme.typography.labelMedium,
                color = TealAccent
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, BorderColor)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Volume Control
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(BrandGreenHover, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (volume == 0f) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                tint = BrandOffWhite
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Bildirim Ses Seviyesi",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "%${volume.toInt()}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = BrandGoldLight
                                )
                            }
                            Text(
                                text = "Bildirim sesi için genel ses düzeyi",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Slider(
                        value = volume,
                        onValueChange = { newVal ->
                            ErrorUtils.safeUiAction(context) {
                                volume = newVal
                                SoundSettingsManager.setVolume(context, newVal.toInt())
                            }
                        },
                        valueRange = 0f..100f,
                        steps = 100,
                        colors = SliderDefaults.colors(
                            thumbColor = BrandGoldLight,
                            activeTrackColor = BrandGreenHover,
                            inactiveTrackColor = DarkSurfaceSecondary
                        ),
                        modifier = Modifier.testTag("volume_slider")
                    )

                    HorizontalDivider(color = BorderColor)

                    // Vibration Control — satır tek anahtar düğümü (etiket + Switch birlikte okunur, ≥48dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = vibrationEnabled,
                                role = Role.Switch,
                                onValueChange = { isChecked ->
                                    ErrorUtils.safeUiAction(context) {
                                        vibrationEnabled = isChecked
                                        SoundSettingsManager.setVibrationEnabled(context, isChecked)
                                        if (isChecked) {
                                            SoundSettingsManager.vibrateDevice(context)
                                        }
                                    }
                                }
                            )
                            .testTag("vibration_switch"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(BrandGreenHover, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Vibration,
                                    contentDescription = null,
                                    tint = BrandOffWhite
                                )
                            }

                            Column {
                                Text(
                                    text = "Titreşim",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Çağrı geldiğinde cihaz titresin",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        Switch(
                            checked = vibrationEnabled,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = BrandOffWhite,
                                checkedTrackColor = StatusGreen,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = DarkSurfaceSecondary
                            ),
                            modifier = Modifier.testTag("vibration_switch")
                        )
                    }

                    // F3: sipariş fişi sesleri (yeni fiş / hazır fiş). Yalnızca sipariş özelliği açıkken görünür.
                    if (com.example.utils.FeatureFlags.ORDERS_ENABLED) {
                        HorizontalDivider(color = BorderColor)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(
                                    value = ticketAlerts,
                                    role = Role.Switch,
                                    onValueChange = { isChecked ->
                                        ErrorUtils.safeUiAction(context) {
                                            ticketAlerts = isChecked
                                            SoundSettingsManager.setTicketAlertsEnabled(context, isChecked)
                                        }
                                    }
                                )
                                .testTag("ticket_alerts_switch"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Sipariş fişi sesleri",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Yeni fiş geldiğinde ve fişiniz hazır olduğunda ses çal",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            Switch(
                                checked = ticketAlerts,
                                onCheckedChange = null,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BrandOffWhite,
                                    checkedTrackColor = StatusGreen,
                                    uncheckedThumbColor = TextSecondary,
                                    uncheckedTrackColor = DarkSurfaceSecondary
                                )
                            )
                        }
                    }

                    HorizontalDivider(color = BorderColor)

                    // Sessiz/DND modunda çalma (USAGE_ALARM) — satır tek anahtar düğümü
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = playInSilentMode,
                                role = Role.Switch,
                                onValueChange = { isChecked ->
                                    ErrorUtils.safeUiAction(context) {
                                        playInSilentMode = isChecked
                                        SoundSettingsManager.setPlayInSilentMode(context, isChecked)
                                    }
                                }
                            )
                            .testTag("silent_mode_switch"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(BrandGreenHover, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    tint = BrandOffWhite
                                )
                            }

                            Column {
                                Text(
                                    text = "Sessiz modda da çal",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Cihaz sessiz veya Rahatsız Etme modundayken de çağrı sesi çalar. Ses seviyesi cihazın alarm ses seviyesine bağlıdır.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        Switch(
                            checked = playInSilentMode,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = BrandOffWhite,
                                checkedTrackColor = StatusGreen,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = DarkSurfaceSecondary
                            ),
                        )
                    }
                }
            }

            // Pil optimizasyonu: izin verilene kadar kalıcı (ana ekran bandı kapatılsa da burada kalır)
            if (BatteryOptimization.shouldShowSettingsRow(batteryIgnoring)) {
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("battery_settings_row"),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.BatteryAlert,
                            contentDescription = null,
                            tint = TextSecondary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Pil optimizasyonu", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                            Text(
                                "Çağrı bildirimlerini zamanında alabilmek için uygulamayı pil tasarrufundan muaf tutun.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        TextButton(
                            onClick = {
                                ErrorUtils.safeUiAction(context, "Pil ayarlarına erişilemedi") {
                                    BatteryOptimization.requestIgnore(context)
                                }
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("battery_settings_action")
                        ) {
                            Text("İzin Ver", style = MaterialTheme.typography.labelLarge, color = BrandGoldLight)
                        }
                    }
                }
            }

            // Overall Sample Test Button
            Button(
                onClick = {
                    ErrorUtils.safeUiAction(context) {
                        SoundSettingsManager.playSoundAndVibrateForCallType(context, "garson", com.example.utils.SoundPolicy.KIND_PREVIEW)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("test_sample_call_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandGreenHover,
                    contentColor = BrandOffWhite
                ),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = BrandGoldLight,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Örnek Bildirim ve Titreşimi Test Et",
                    style = MaterialTheme.typography.labelLarge)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CallTypeSoundCard(
    title: String,
    description: String,
    icon: ImageVector,
    selectedSoundId: String,
    volume: Int,
    testTagPrefix: String,
    onSoundSelected: (String) -> Unit
) {
    val context = LocalContext.current
    var isExpanded by remember { mutableStateOf(false) }

    val currentOption = SoundSettingsManager.SOUND_OPTIONS.find { it.id == selectedSoundId }
        ?: SoundSettingsManager.SOUND_OPTIONS.first()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, BorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(BrandGreenHover, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = BrandOffWhite
                        )
                    }

                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                // Listen / Test Button - Subtle Gold Accent Border
                OutlinedButton(
                    onClick = {
                        ErrorUtils.safeUiAction(context) {
                            if (selectedSoundId != "silent") {
                                SoundSettingsManager.playSoundById(context, selectedSoundId, volume)
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("test_sound_${testTagPrefix}_button"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null, // metin "Dinle" zaten okunur
                        tint = BrandGoldLight,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Dinle",
                        color = BrandOffWhite,
                        style = MaterialTheme.typography.labelMedium)
                }
            }

            // Sound Selector Box / Dropdown
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(DarkSurfaceSecondary)
                    .clickable { isExpanded = !isExpanded }
                    .heightIn(min = 48.dp)
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (selectedSoundId == "silent") Icons.AutoMirrored.Filled.VolumeMute else Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = if (selectedSoundId == "silent") TextSecondary else BrandOffWhite,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = currentOption.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary)
                    }

                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = TextSecondary
                    )
                }
            }

            // Expanded Options
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(DarkBg)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SoundSettingsManager.SOUND_OPTIONS.forEach { option ->
                        val isSelected = option.id == selectedSoundId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) BrandGreenHover else Color.Transparent)
                                .selectedChip(isSelected)
                                .clickable {
                                    ErrorUtils.safeUiAction(context) {
                                        onSoundSelected(option.id)
                                        isExpanded = false
                                        if (option.id != "silent") {
                                            SoundSettingsManager.playSoundById(context, option.id, volume)
                                        }
                                    }
                                }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = option.name,
                                color = if (isSelected) BrandOffWhite else TextPrimary,
                                style = MaterialTheme.typography.bodyMedium
                            )

                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Seçildi",
                                    tint = BrandGold,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
