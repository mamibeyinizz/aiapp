package com.example

import androidx.core.net.toUri
import androidx.core.content.edit
import androidx.compose.material.icons.filled.Close
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.*
import com.example.utils.BatteryOptimization
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel
import androidx.compose.runtime.saveable.rememberSaveable

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onStart() { super.onStart(); com.example.utils.AppForeground.onStart() }
    override fun onStop() { com.example.utils.AppForeground.onStop(); super.onStop() }

    /** F8: fiş bildirimine dokunuldu → hedef ekran (rol ekranı tüketir). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.setPushTarget(intent.getStringExtra(com.example.utils.TicketPush.EXTRA_TARGET))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) viewModel.setPushTarget(intent?.getStringExtra(com.example.utils.TicketPush.EXTRA_TARGET))
        // MapLibre artık yalnızca harita ekranı açılınca başlatılıyor (LocationComponents).
        // Uygulama her zaman koyu tema: sistem açık temadayken de durum ve navigasyon çubuğu simgeleri açık renk olsun.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MyApplicationTheme {
                val context = LocalContext.current
                val userRole by viewModel.userRole.collectAsStateWithLifecycle()

                // Battery Optimizations state check
                var isIgnoringBattery by remember { mutableStateOf(true) }
                var batteryBannerDismissed by remember { mutableStateOf(BatteryOptimization.isBannerDismissed(context)) }
                LaunchedEffect(Unit) {
                    isIgnoringBattery = BatteryOptimization.isIgnoring(context)
                }

                // Bildirimler kalıcı kapalıysa (izin kalıcı red veya ayarlardan kapatılmış) şerit.
                val notifPrefs = remember { context.getSharedPreferences("qr_servis_prefs", Context.MODE_PRIVATE) }
                var notificationsBlocked by remember { mutableStateOf(isNotificationPermanentlyBlocked()) }
                var notifBannerDismissedAt by remember { mutableStateOf(notifPrefs.getLong(PREF_NOTIF_BANNER_DISMISSED_AT, 0L)) }
                val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
                        // Ayarlardan dönünce yeniden kontrol
                        if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) notificationsBlocked = isNotificationPermanentlyBlocked()
                    }
                    lifecycleOwner.lifecycle.addObserver(obs)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
                }

                // Dynamic permission request for POST_NOTIFICATIONS (Android 13+)
                var hasNotificationPermission by remember {
                    mutableStateOf(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                        } else {
                            true
                        }
                    )
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    hasNotificationPermission = isGranted
                    notifPrefs.edit { putBoolean(PREF_NOTIF_REQUESTED, true) }
                    notificationsBlocked = isNotificationPermanentlyBlocked()
                    if (!isGranted) {
                        Toast.makeText(
                            context,
                            "Anlık bildirimler için bildirim izni vermeniz önerilir.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

                // Auto request permission on app start or login
                LaunchedEffect(userRole) {
                    if (userRole.isNotEmpty() && !hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = BrandDeepForest,
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                            .background(BrandDeepForest)
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Suggest ignore battery optimization banner if not ignoring and user is manager/waiter
                            if (BatteryOptimization.shouldShowBanner(isIgnoringBattery, userRole, batteryBannerDismissed)) {
                                BatteryOptimizationBanner(
                                    onRequestIgnore = {
                                        BatteryOptimization.requestIgnore(context)
                                        // Refresh state
                                        isIgnoringBattery = BatteryOptimization.isIgnoring(context)
                                    },
                                    onDismiss = {
                                        BatteryOptimization.setBannerDismissed(context, true)
                                        batteryBannerDismissed = true
                                    }
                                )
                            }

                            if (notificationsBlocked && userRole.isNotEmpty() &&
                                System.currentTimeMillis() - notifBannerDismissedAt >= NOTIF_BANNER_SNOOZE_MS
                            ) {
                                NotificationsBlockedBanner(
                                    onOpenSettings = { openAppNotificationSettings(context) },
                                    onDismiss = {
                                        val now = System.currentTimeMillis()
                                        notifBannerDismissedAt = now
                                        notifPrefs.edit { putLong(PREF_NOTIF_BANNER_DISMISSED_AT, now) }
                                    }
                                )
                            }

                            // Firestore dinleyici hatası (izin / ağ / diğer)
                            val listenerError by viewModel.listenerError.collectAsStateWithLifecycle()
                            val currentListenerError = listenerError
                            if (currentListenerError != null && userRole.isNotEmpty()) {
                                ListenerErrorBanner(
                                    error = currentListenerError,
                                    onRetry = { viewModel.retryFailedListeners() }
                                )
                            }

                            // Router based on User Role State
                            AnimatedContent(
                                targetState = userRole,
                                transitionSpec = {
                                    fadeIn() togetherWith fadeOut()
                                },
                                label = "screen_navigation"
                            ) { role ->
                                when (role) {
                                    "" -> {
                                        LoginScreen(viewModel = viewModel)
                                    }
                                    "admin" -> {
                                        var currentBranchId by rememberSaveable { mutableStateOf<String?>(null) }
                                        if (currentBranchId == null) {
                                            AdminMainScreen(
                                                viewModel = viewModel,
                                                onBranchClick = { currentBranchId = it }
                                            )
                                        } else {
                                            BranchDetailScreen(
                                                viewModel = viewModel,
                                                branchId = currentBranchId!!,
                                                onBackClick = { currentBranchId = null }
                                            )
                                        }
                                    }
                                    "mudur" -> {
                                        ManagerMainScreen(viewModel = viewModel)
                                    }
                                    "garson" -> {
                                        WaiterMainScreen(viewModel = viewModel)
                                    }
                                    "mutfak", "bar", "komi" -> {
                                        StaffMainScreen(viewModel = viewModel)
                                    }
                                    else -> {
                                        LoginScreen(viewModel = viewModel)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * true: bildirimler kapalı ve uygulama artık izin diyaloğu gösteremiyor.
     * API 33+: izin reddedilmiş, daha önce sorulmuş ve rationale gösterilemiyor (kalıcı red);
     * ya da izin var ama kullanıcı ayarlardan kapatmış. API < 33: ayarlardan kapatılmış.
     */
    private fun isNotificationPermanentlyBlocked(): Boolean {
        if (androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) return true
        val asked = getSharedPreferences("qr_servis_prefs", Context.MODE_PRIVATE).getBoolean(PREF_NOTIF_REQUESTED, false)
        return asked && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
        }
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            timber.log.Timber.tag("MainActivity").w(e, "Bildirim ayarları açılamadı")
        }
    }

    private companion object {
        const val PREF_NOTIF_REQUESTED = "notif_permission_requested"
        const val PREF_NOTIF_BANNER_DISMISSED_AT = "notif_banner_dismissed_at"
        const val NOTIF_BANNER_SNOOZE_MS = 24 * 60 * 60 * 1000L
    }
}

@Composable
fun NotificationsBlockedBanner(onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .testTag("notifications_blocked_banner"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Bildirimler kapalı. Çağrıları kaçırmamak için açın.",
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onOpenSettings,
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover)
            ) {
                Text(text = "Ayarları aç", style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onDismiss) {
                Icon(imageVector = Icons.Default.Close, contentDescription = "Kapat", tint = TextSecondary)
            }
        }
    }
}

@Composable
fun ListenerErrorBanner(error: com.example.utils.UiError, onRetry: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .testTag("listener_error_banner"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = error.message,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            if (error.retryable) {
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreenHover)
                ) {
                    Text(text = com.example.utils.UiError.RETRY_LABEL, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun BatteryOptimizationBanner(onRequestIgnore: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .testTag("battery_optimization_banner"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.BatteryAlert,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pil Optimizasyon Uyarısı",
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelLarge)
                Text(
                    text = "Çağrı bildirimlerini zamanında alabilmek için pil tasarrufundan muaf tutmanız önerilir.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    com.example.utils.ErrorUtils.safeUiAction(context, "Pil ayarlarına erişilemedi") {
                        onRequestIgnore()
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandGreenHover,
                    contentColor = TextPrimary
                ),
                border = androidx.compose.foundation.BorderStroke(1.dp, BrandGold.copy(alpha = 0.4f)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("İzin Ver", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("battery_banner_dismiss")
            ) {
                Text("Kapat", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
